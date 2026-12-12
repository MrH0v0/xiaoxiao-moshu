package dev.cleavetime.net;

/** Positions in the 512 x 288 logical pixel grid of the brain and clock artwork. */
public final class MindDial {
    public static final int X=256, Y=109;
    public enum Seal {
        HOLY("holy", SpellNet.Mode.EXCALIBUR,254,44,36,39,0xffe4a0),
        WARD("ward", SpellNet.Mode.RHO_AIAS,197,61,36,34,0xefb5f2),
        CLEAVE("cleave",SpellNet.Mode.CLEAVE,169,109,43,40,0xddacff),
        FOLD("fold",SpellNet.Mode.FOLD,291,77,27,26,0x76e9e4),
        AUTO("auto",SpellNet.Mode.FOLD_AUTO,320,46,32,30,0x94f2e5),
        TIME("time",SpellNet.Mode.TIME,345,107,33,34,0xffdda0),
        BLAST("blast",SpellNet.Mode.EXPLOSION,315,151,36,37,0xffac80),
        MORGAN("morgan",SpellNet.Mode.MORGAN,253,166,36,39,0xf39bbb),
        EA("ea",SpellNet.Mode.EA,195,155,36,37,0xffa58c),
        VAULT("vault",SpellNet.Mode.VAULT,222,134,26,26,0xffd36c);
        public final String art;
        public final SpellNet.Mode mode;
        public final int x,y,w,h,color;
        Seal(String art,SpellNet.Mode mode,int x,int y,int w,int h,int color) {
            this.art=art; this.mode=mode; this.x=x; this.y=y; this.w=w; this.h=h; this.color=color;
        }
    }
    private MindDial() {}
    public static Seal hit(double x,double y) {
        double dx=x-X,dy=y-Y,r=Math.hypot(dx,dy);
        if (r<21) return null;
        Seal best=null;
        double distance=1;
        for (Seal s:Seal.values()) {
            double u=(x-s.x)/(s.w*.5+5),v=(y-s.y)/(s.h*.5+5),d=u*u+v*v;
            if(d<distance) { best=s; distance=d; }
        }
        if (best!=null) return best;
        double a=(Math.toDegrees(Math.atan2(dx,-dy))+360)%360;
        if (a<23 || a>=338) return Seal.HOLY;
        if (a<68) return r<64 ? Seal.FOLD : Seal.AUTO;
        if (a<113) return r>=53 ? Seal.TIME : null;
        if (a<158) return Seal.BLAST;
        if (a<203) return Seal.MORGAN;
        if (a<248) return r<58 ? Seal.VAULT : Seal.EA;
        return a<293 ? Seal.CLEAVE : Seal.WARD;
    }
    public static int hour(double x,double y,int previous) {
        double dx=x-X,dy=y-Y;
        if (Math.hypot(dx,dy)<19) return 0;
        double angle=Math.toDegrees(Math.atan2(dx,-dy));
        if (previous>0 && Math.abs(Math.IEEEremainder(angle-previous*30,360))<16.2) return previous;
        int tick=Math.floorMod((int)Math.round(angle/30),12);
        return tick==0 ? 12 : tick;
    }
}
