"""Paint the sword faces and wheel portraits. Source shapes follow the Aniplex and Movic props."""
from pathlib import Path
import math
import sys
from PIL import Image, ImageDraw

OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[2] / "src/main/resources/assets/cleavetime/textures/effect"
OUT.mkdir(exist_ok=True, parents=True)
W, H = 256, 1024

def paint(dark):
    im = Image.new("RGBA", (W,H))
    d = ImageDraw.Draw(im)
    def poly(points, color):
        d.polygon(points, fill=color)
    def line(points, color, width):
        d.line(points, fill=color, width=width, joint="curve")
    def mirrored(points):
        return [(256-x,y) for x,y in reversed(points)]
    def metal(shape, stops):
        mask=Image.new("L",im.size)
        ImageDraw.Draw(mask).polygon(shape,fill=255)
        strip=Image.new("RGBA",(W,1))
        for x in range(W):
            a,b=next(((a,b) for a,b in zip(stops,stops[1:]) if x<=b[0]),(stops[-2],stops[-1]))
            t=min(1,max(0,(x-a[0])/(b[0]-a[0])))
            ca=bytes.fromhex(a[1]); cb=bytes.fromhex(b[1])
            strip.putpixel((x,0),tuple(round(i+(j-i)*t) for i,j in zip(ca,cb))+(255,))
        im.paste(strip.resize(im.size),mask=mask)
    # The blade stays almost parallel down to its short lancet point.
    edge=[(128,12),(113,37),(104,60),(102,91),(98,460),(95,762),(95,788)]
    blade=edge+mirrored(edge)[1:]
    silver=[(0,"c6cfcc"),(96,"f8fbf4"),(102,"edf1e8"),(112,"c0cbcd"),(126,"e9ece6"),(128,"f9f8ea"),(131,"afb7ba"),(149,"c9d0cb"),(155,"f1f2e1"),(164,"919ca0"),(255,"989e9c")]
    iron=[(0,"15161c"),(94,"6b6873"),(100,"29282f"),(107,"15141c"),(127,"292932"),(130,"15141c"),(149,"16151b"),(156,"393943"),(164,"696571"),(255,"15141c")]
    metal(blade,iron if dark else silver)
    if dark:
        # Four linked open annuli and their little nodes become a single hairline to the point.
        bright="#e33142"; mid="#a52131"
        line([(128,42),(128,161)],mid,2)
        d.arc((122,155,134,167),-65,257,fill=bright,width=3)
        line([(128,168),(128,452)],bright,3)
        for y,r in [(478,19),(531,22),(590,24),(654,26)]:
            d.arc((128-r,y-r,128+r,y+r),-79,82,fill=bright,width=4)
            d.arc((128-r,y-r,128+r,y+r),96,257,fill=bright,width=4)
            d.ellipse((125,y-r-3,131,y-r+3),fill=bright)
            d.ellipse((125,y+r-3,131,y+r+3),fill=bright)
        for a,b in [(452,459),(497,509),(553,566),(614,628),(680,702),(725,770)]:
            line([(128,a),(128,b)],bright,3)
        d.ellipse((116,702,140,726),fill=bright)
        d.arc((119,735,137,753),190,522,fill=bright,width=3)
    else:
        # Short low-contrast engraving immediately above the gilded throat.
        for i in range(7):
            y=499+i*10; s=1 if i%3 else -1
            line([(129+s*5,y),(127-s*4,y+2),(127+s*2,y+5),(128-s*4,y+8)],"#949788",2)
            if i%2==0:line([(132,y+2),(135,y+1)],"#9da08f",1)
        outer=[(128,581),(156,607),(159,748),(147,782),(109,782),(97,748),(100,607)]
        metal(outer,[(0,"76501f"),(97,"9b702d"),(103,"fee28a"),(118,"c29643"),(131,"f5d781"),(148,"daa94d"),(154,"8f652b"),(165,"ffe9a3"),(255,"915f2e")])
        inner=[(128,593),(150,614),(150,730),(143,757),(113,757),(106,730),(106,614)]
        poly(inner,"#182f64")
        poly([(128,608),(137,632),(133,633),(133,661),(145,674),(145,681),(134,676),(132,703),(142,720),(135,717),(128,733),(122,717),(114,720),(124,703),(122,676),(111,682),(111,674),(123,660),(123,633),(119,632)],"#e3bb65")
        for sign in (-1,1):
            poly([(128+sign*x,y) for x,y in [(3,752),(5,730),(11,719),(22,711),(20,732),(13,743)]],"#dfb660")
        poly([(128,737),(135,751),(128,763),(121,751)],"#172847")
    grip=[(111,787),(145,787),(143,819),(139,946),(139,977),(117,977),(117,946),(113,819)]
    leather=[(0,"151317"),(111,"101017"),(117,"35313c"),(123,"23222c"),(132,"15141b"),(139,"32313b"),(145,"15151b"),(255,"101015")] if dark else [(0,"17264b"),(111,"0f193d"),(116,"243a71"),(122,"394f87"),(128,"23386b"),(138,"132349"),(145,"293f70"),(255,"14264b")]
    metal(grip,leather)
    gold=[(0,"906532"),(18,"d2a44f"),(51,"f6d57f"),(89,"c39a47"),(122,"e3bd65"),(142,"f6d781"),(165,"c09948"),(201,"deba67"),(237,"ba8e41"),(255,"8b6230")]
    black=[(0,"211c25"),(20,"36313b"),(59,"211f29"),(103,"292731"),(132,"39343d"),(169,"211e27"),(232,"332c35"),(255,"18171d")]
    for lo,hi,w in [(793,815,18),(970,984,14),(983,995,16)]:
        metal([(128-w,lo),(128+w,lo),(128+w,hi-4),(128+w-3,hi),(131-w,hi),(128-w,hi-4)],black if dark else gold)
    top=[(10,731),(38,741),(76,754),(105,760),(128,762),(151,760),(180,754),(218,741),(246,731)]
    bottom=[(236,771),(208,781),(170,796),(145,801),(128,803),(111,801),(86,796),(48,781),(20,771)]
    metal(top+bottom,black if dark else gold)
    line(top,"#504753" if dark else "#ffdf8d",3)
    line(bottom,"#121016" if dark else "#8d692b",3)
    if dark:
        for sign in (-1,1):
            line([(128+sign*x,y) for x,y in [(1,777),(15,771),(33,772),(52,770),(77,762),(106,747)]],"#c52837",3)
        line([(127,766),(135,776),(128,784),(120,776),(127,766)],"#bd293b",2)
    else:
        shape=[(13,748),(44,760),(76,775),(117,768)]
        line(shape,"#253353",4);line(mirrored(shape),"#253353",4)
    name="morgan" if dark else "excalibur"
    im.save(OUT/(name+"_sword.png"),optimize=True)
    # Keep the throat/rings visible at the wheel's 24 logical pixels.
    wheel=im.crop((0,340,256,1000)).resize((24,64),Image.Resampling.LANCZOS)
    wheel=wheel.rotate(-24,resample=Image.Resampling.BICUBIC,expand=True)
    wheel.save(OUT/(name+"_wheel.png"),optimize=True)

if __name__=="__main__":
    paint(False)
    paint(True)
