package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerSculpt.*;
import static dev.cleavetime.client.AvengerFlame.*;

/** Small, closed banks of soot. The hot part rides the folded edge of each volume. */
final class AvengerFire {
    final Ink out,glow;
    final AvengerCinders fire;
    final Vec3 eye;
    final boolean low;
    final int soil;
    AvengerFire(Ink out,Ink glow,Vec3 eye,boolean low,int soil,AvengerCinders fire) {
        this.fire=fire;
        this.out=out;
        this.glow=glow;
        this.eye=eye;
        this.low=low;
        this.soil=soil;
    }
    private Vec3 width(Vec3 d,Vec3 p) {
        Vec3 x=d.cross(eye.subtract(p)).normalize();
        if(x.lengthSqr()<.1)x=d.cross(Y).normalize();
        return x.lengthSqr()<.1?X:x;
    }

    /** A falloff in two real planes. The ground plane is used only at known supporting blocks. */
    void light(Vec3 at,Vec3 dx,Vec3 dy,int rgb,double opacity) {
        if(opacity<2 || dx.lengthSqr()<1e-5 || dy.lengthSqr()<1e-5) return;
        int n=low?7:12;
        Ink surface=rgb==0x09061b||rgb==0x06384a?out:glow;
        if(surface==glow)opacity*=.78*ramp(at.distanceTo(eye),.67,1.88);
        Vec3 last=dx;
        for(int i=1;i<=n;i++) {
            double q=i*Math.PI*2/n;
            Vec3 next=dx.scale(Math.cos(q)).add(dy.scale(Math.sin(q)));
            surface.face(at,at,at.add(next),at.add(last),rgb,a(opacity*.38),0);
            if(!low) surface.face(at,at,at.add(next.scale(.42)),at.add(last.scale(.42)),rgb,a(opacity*.62),0);
            last=next;
        }
    }
    void heat(Vec3 p,double r,double strength) {
        if(strength<.02)return;
        Vec3 n=along(p,eye),x=width(n,p);
        light(p,x.scale(r),n.cross(x).scale(r),0x05ffd4,strength*114);
    }

    /** Each lobe is a crushed, turning hexagonal section. A new tongue grows out of the
     * hot flank, then detaches as a coal. No constant-width train behind a moving joint. */
    void lick(Vec3 from,Vec3 run,Vec3 lift,double r,double phase,double energy,boolean large) {
        if(r<.009 || energy<.035 || run.lengthSqr()<.0006)return;
        Vec3 d=run.normalize(),x=width(d,from),z=x.cross(d);
        double near=from.add(d.scale(Math.clamp(eye.subtract(from).dot(d),0,run.length()))).distanceTo(eye);
        energy*=ramp(near,.72,1.76);
        if(energy<.03)return;
        int n=low?4:large?12:7;
        Vec3 lastL=null,lastR=null,lastA=null,lastB=null,leftGlow=null,rightGlow=null;
        Vec3 middle=null;
        int alpha=a(251*energy);
        for(int j=0;j<=n;j++) {
            double t=j/(double)n,f=1-t;
            double fire=phase+5.87*t+2.7*t*t, roll=Math.sin(fire);
            double l=r*(.15+.85*Math.sqrt(Math.sin(Math.PI*Math.pow(t,.67))))*(1-t*.69);
            double shear=.39*Math.sin(phase-3.62*t);
            Vec3 h=x.scale(Math.cos(shear)).add(z.scale(Math.sin(shear)));
            Vec3 depth=h.cross(d);
            Vec3 c=from.add(run.scale(t)).add(lift.scale(t*t*(2.5-1.5*t)))
                    .add(x.scale(r*t*(.65*roll+.097*Math.cos(2.48*fire))))
                    .add(z.scale(r*t*.54*Math.cos(fire)));
            double noise=seed(j*7+25);
            Vec3 lft=c.subtract(h.scale(l*(.77+.39*noise+.17*roll)));
            Vec3 rgt=c.add(h.scale(l*(1.18-.38*noise-.24*Math.cos(fire))));
            Vec3 front=c.add(depth.scale(l*.83)),back=c.subtract(depth.scale(l*.89));
            Vec3 gl=lft.subtract(h.scale(l*(.17+.44*noise)*(.6+.4*roll)));
            Vec3 gr=rgt.add(h.scale(l*(.25+.29*roll*roll)*(.7+.3*Math.cos(fire))));
            if(j==n/2)middle=c;
            if(j>0) {
                int body=a(alpha*(1-.47*t*t));
                int thin=a(alpha*(.46+.54*roll*roll));
                int cold=t>.8?0x0a4254:0x091b32;
                out.face(lastL,lft,front,lastA,0x030410,body,body);
                out.face(lastA,front,rgt,lastR,cold,body,body);
                out.face(lastR,rgt,back,lastB,0x040817,body,body);
                out.face(lastB,back,lft,lastL,0x040716,body,body);
                out.face(lastL,lft,gl,leftGlow,roll>.14?0x33ffe1:0x138da0,thin,a(thin*.16));
                if(roll>-.42)glow.face(lastL,lft,gl,leftGlow,0x21ffdf,a(154*energy),0);
                if(large && roll<.52) {
                    Vec3 rim=gr.add(h.scale(l*.59));
                    glow.face(lastR,rgt,rim,rightGlow,JADE,a(95*energy),0);
                }
                if(roll<.61) out.face(lastR,rgt,gr,rightGlow,roll<-.38?0x84ffc7:0x0cdaba,alpha,a(thin*.23));
                // Detached tips, with air between the teeth of adjacent flames.
                if(large && j>1 && j<n && (j&1)==0) {
                    Vec3 tooth=gr.add(run.scale(.11+.14*noise)).add(h.scale(r*f*(.54+noise))).add(lift.scale(.23));
                    Vec3 anchor=gr.lerp(lastR,.61);
                    out.face(lastR,anchor,tooth,gr,0x062032,body,thin);
                    out.face(gr,tooth,tooth.add(h.scale(.018)),gr.add(h.scale(r*.22)),JADE,thin,0);
                }
            }
            lastA=front;lastB=back;lastL=lft;lastR=rgt;leftGlow=gl;rightGlow=gr;
        }
        if(large) {
            heat(middle,r*2.53,energy*.68);
            Vec3 u=from.add(run).add(lift);
            for(int j=0;j<(low?1:4);j++) {
                double f=seed(j+2)*Math.cos(phase+j);
                Vec3 at=u.add(x.scale(f*r*1.21)).add(d.scale((j+1)*r*.49));
                shard(out,at,d.scale(r*(.28+.12*f)).add(0,r*.11,0),x.scale((.045+.05*seed(j))*r),
                        j==0?ICE:j==1?0x061b28:JADE,a(202*energy));
            }
        }
    }
    // A hot seam of a burning volume. It tapers along the tangent, not along the observer's horizon.
    void glint(Vec3 center,Vec3 tangent,double size,double energy) {
        if (energy<.02 || size<.001)return;
        double attenuation=ramp(eye.distanceTo(center),.53,1.74);
        if(attenuation<.04)return;
        Vec3 x=width(tangent.normalize(),center).scale(size);
        Vec3 a=center.subtract(tangent.scale(.55)),b=center.add(tangent);
        int peak=a(energy*246*attenuation);
        out.face(a,center.add(x),b,center.subtract(x),ICE,peak,peak);
        // Only the central vertex is luminous. Both ends of a flying coal fade to zero.
        Vec3 blur=x.scale(4.14),one=center.add(blur),two=center.subtract(blur);
        int halo=a(peak*.77);
        glow.face(center,center,a,one,0x2dffbc,halo,0);
        glow.face(center,center,one,b,0x2dffdc,halo,0);
        glow.face(center,center,b,two,0x2dffbc,halo,0);
        glow.face(center,center,two,a,0x2dffdc,halo,0);
    }

    // The pressure front breaks out from the seam under the supporting foot. The
    // cold, wider lip remains visible after the fine incandescent branch has died.
    void stone(Vec3 at,Vec3 direction,double t,double power,int key) {
        if(t<0 || t>=29 || eye.distanceToSqr(at)>36*36) return;
        Vec3 d=new Vec3(direction.x,0,direction.z).normalize();
        if(d.lengthSqr()<.1)d=Z;
        Vec3 side=d.cross(Y),p=at.add(0,.019,0);
        double fire=bell(t,-.42,.52,7.16);
        double charred=1-ramp(t,7,29);
        double radius=power*(.57+.55*ramp(t,-.55,2));
        light(p,d.scale(radius*1.15),side.scale(radius*.74),0x09061b,247*charred);
        light(p.add(0,.003,0),d.scale(radius*2.43),side.scale(radius*1.74),0x15ffd4,232*fire);
        for(int i=0;i<(low?4:8);i++) {
            double angle=i*2.397+.27*key;
            Vec3 spoke=d.scale(Math.cos(angle)*1.28+.29).add(side.scale(Math.sin(angle)*.85));
            Vec3 start=p.add(spoke.scale(.08));
            for(int j=0;j<4;j++) {
                double f=seed(key*3+17*i+7*j);
                Vec3 tip=start.add(spoke.scale(radius*(.098+.21*f))).add(side.scale((f-.44)*.34*radius));
                Vec3 w=spoke.cross(Y).scale((.038-.008*j)*power);
                out.face(start.subtract(w),start.add(w),tip.add(w.scale(.62)),tip.subtract(w.scale(.62)),
                        INK,a(246*charred),a(185*charred));
                if(fire>.045 && f>.12)out.face(start,start.add(w),tip.add(w.scale(.28)),tip,
                        f>.48?JADE:SEA,a(fire*245),a(fire*189));
                start=tip;
            }
            if(t<6 && i%2==0) {
                Vec3 root=p.add(spoke.scale(.33*radius));
                lick(root,spoke.scale(.24).add(0,.57*fire,0),d.scale(-.31),.122*fire,t+i,fire,false);
            }
            for(int j=0;j<(low?1:3);j++) {
                double k=seed(47*i+5*j+key);
                double age=Math.min(1,t/(3.43+k*3.18));
                Vec3 step=spoke.scale((.31+.78*k)*power);
                Vec3 ash=p.add(step.scale(age*(2-age))).add(0,age*(1-age)*(.92+2.46*k),0);
                Vec3 one=side.scale(.018+k*.064).add(0,.025*(1-age),0);
                Vec3 two=d.scale(.063-.027*seed(79*j+i)).add(0,.03*(1-age),0);
                shard(out,ash,one,two,j==0?tint(soil,1.24):0x141325,a(238*charred));
                if(j==1 && t<8)
                    shard(out,ash.add(0,.235*t,.053),one.scale(.72).add(0,.05,0),two.scale(.47),JADE,a(fire*219));
            }
        }
    }
}
