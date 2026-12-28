package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.AvengerMotion.*;

/** Model-space geometry. The same facets also form the fixed silhouettes at true departure sites. */
final class AvengerSculpt {
    private AvengerSculpt() {}
    interface Ink {
        // outer < 0 is a depth-writing face, otherwise a glass quad fading across AB -> DC.
        void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb,int alpha,int outer);
    }
    interface Space { Vec3 at(Vec3 p); }
    static Ink place(Ink ink,Space x) {
        return (a,b,c,d,col,alpha,outer)->ink.face(x.at(a),x.at(b),x.at(c),x.at(d),col,alpha,outer);
    }
    static int tint(int c,double k) {
        int r=(int)Math.clamp((c>>16&255)*k,0,255),g=(int)Math.clamp((c>>8&255)*k,0,255);
        return r<<16 | g<<8 | (int)Math.clamp((c&255)*k,0,255);
    }
    static void box(Ink o,Bone b,double x,double start,double z,double w,double h,double depth,int color,int alpha) {
        Vec3 a=b.point(x-w*.5,start,z-depth*.5),r=b.x().scale(w),d=b.y().scale(h),v=b.z().scale(depth);
        Vec3 ar=a.add(r),ad=a.add(d),av=a.add(v),ard=ar.add(d),arv=ar.add(v),adv=ad.add(v),all=ard.add(v);
        int mode=alpha>=246?-1:alpha;
        o.face(a,ad,ard,ar,tint(color,.98+.19*b.z().y),alpha,mode);
        o.face(av,arv,all,adv,tint(color,.72-.2*b.z().y),alpha,mode);
        o.face(ar,ard,all,arv,tint(color,.79-.22*b.x().y),alpha,mode);
        o.face(av,adv,ad,a,tint(color,1.15+.23*b.x().y),alpha,mode);
        o.face(a,ar,arv,av,tint(color,1+.35*b.y().y),alpha,mode);
        o.face(adv,all,ard,ad,tint(color,.69-.24*b.y().y),alpha,mode);
    }

    static void cuff(Ink out,Bone b,int hand,double close,double energy,int alpha) {
        // Wide elbow cup, converging iron lames, one chipped jade inlay and four clenched knuckles.
        double n=b.length()/5.85;
        int edge=tint(0x56fadb,.52+.48*energy);
        box(out,b,0,-1.15*n,0,4.26,4.94*n,4.10,0x102039,alpha);
        box(out,b,0,-.76*n,0,4.51,.83*n,4.38,0x284965,alpha);
        box(out,b,0,.14*n,0,4.42,.21*n,4.23,edge,alpha);
        box(out,b,0,2.55*n,0,3.94,1.52*n,3.89,0x18394e,alpha);
        box(out,b,0,3.76*n,0,3.92,.32*n,3.78,edge,alpha);
        box(out,b,0,4.02*n,0,3.79,2.02*n,3.47,0x0a1424,alpha);
        box(out,b,-hand*1.88,3.3*n,.14,.37,2.50*n,2.93,0x32617a,alpha);
        for (int i=0;i<4;i++) {
            double y=(5.48-.12*Math.abs(i-1.55))*n;
            box(out,b,(i-1.5)*.88,y,-.05,.81,(1.44+.33*(1-close))*n,3.35,0x20364a,alpha);
            box(out,b,(i-1.5)*.88,y+1.36*n,-1.32,.72,.20*n,.69,edge,alpha);
        }
        box(out,b,hand*1.42,4.82*n,-1.54,1.46,1.81*n,1.29,0x2d5166,alpha);
        Vec3 a=b.point(-hand*2.22,.18*n,.8), c=b.point(-hand*2.22,2.54*n,-.82);
        out.face(a,b.point(-hand*2.22,1.93*n,.63),c,b.point(-hand*2.22,1.15*n,-.78),edge,alpha,-1);
    }

    static void shade(Ink o,Pose p,double fade,boolean low) {
        int a=(int)Math.clamp(fade*255,0,255);
        box(o,p.body(),0,0,0,8,12,4,0x0a1322,a);
        box(o,p.head(),0,-8,0,8,8,8,0x101929,a);
        box(o,p.head(),0,-3.4,-4.04,5.9,.35,.07,0x6effe2,a);
        // The eyebrow, collar and weighted shoulder keep the dark figure legible even at low detail.
        box(o,p.head(),0,-7.86,-4.02,7.93,.29,.11,0x227286,a);
        box(o,p.body(),0,.03,-2.05,7.8,.33,.11,0x1599a3,a);
        // Pick out the head and the twisted spine on a retreating silhouette as well.
        box(o,p.head(),0,-7.84,4.01,7.94,.24,.16,0x187686,a);
        box(o,p.head(),0,-.48,4.03,7.82,.33,.12,0x154454,a);
        box(o,p.body(),0,.14,2.01,7.73,.38,.12,0x36cea7,a);
        for(int s:new int[]{-1,1}) {
            Bone b=p.body();
            o.face(b.point(.12*s,5.4,2.09),b.point(.44*s,3.03,2.09),
                    b.point(3.63*s,.21,2.09),b.point(2.28*s,3.27,2.09),0x2bb097,a,a);
        }
        var shoulder=p.main().upper();
        box(o,shoulder,0,-1.38,0,4.16,.41,4.14,0x184958,a);
        box(o,shoulder,0,-1.41,0,4.18,.13,4.16,0x24cdb1,a);
        box(o,p.body(),0,10.5,0,8.15,1.35,4.18,0x205272,a);
        for(int side:new int[]{-1,1}) {
            Bone boot=p.foot(side);
            box(o,boot,0,0,0,4,boot.length(),4,0x0c1523,a);
            box(o,boot,0,boot.length()-2.85,0,4.21,2.8,4.19,0x132537,a);
            var arm=p.arm(side);
            box(o,arm.upper(),0,-1.25,0,4,arm.upper().length()+1.36,4,0x112032,a);
            if(low) box(o,arm.fore(),0,-.7,0,4,arm.fore().length()+1.45,4,0x173345,a);
            else cuff(o,arm.fore(),side,1,.66,a);
        }
    }
}
