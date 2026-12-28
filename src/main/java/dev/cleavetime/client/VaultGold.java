package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.vault.VaultPattern;
import dev.cleavetime.vault.VaultTreasure;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.VaultMotion.ramp;

/** Chased gold, dark enamel and cut stones. The same faces go to both render paths. */
final class VaultGold {
    /** Per render, even for simultaneous thousand-gate casts. Ordinary rows never spend close-up slots. */
    static final class Budget {
        private int leaders=4, rows=12, strikes=4, chips=12, trails=4;
        boolean wake() { return trails-- > 0; }
        boolean rim(boolean selected,double dist2) {
            return selected ? dist2<70*70 && leaders-- > 0 : dist2<17*17 && rows-- > 0;
        }
        boolean impact(boolean selected,double dist2) {
            return selected ? dist2<64*64 && strikes-- > 0 : dist2<24*24 && chips-- > 0;
        }
    }
    interface Faces {
        void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int rgb,double alpha,boolean glow);
    }
    private static final int LIGHT=0xffedaf, GOLD=0xe59b39, DARK=0x492513;
    private static final Vec3 UP=new Vec3(0,1,0);
    private final Faces faces;
    VaultGold(Faces faces) { this.faces=faces; }

    static int mix(int c,int other,double t) {
        t=Math.clamp(t,0,1);
        int v=0;
        for (int n=0;n<=16;n+=8) v|=(int)Math.round((c>>n&255)*(1-t)+(other>>n&255)*t)<<n;
        return v;
    }
    private void facet(Vec3 a,Vec3 b,Vec3 c,int color,double alpha,boolean glow) {
        faces.quad(a,b,c,c,color,alpha,glow);
    }
    // Tapered four-sided cutting, with a broad plane, a narrow bevel and a shadow face.
    void cut(Vec3 a,Vec3 b,Vec3 width,double thickness,int color,double alpha,boolean glow) {
        if (alpha<=.006) return;
        var axis=b.subtract(a);
        Vec3 mid=a.lerp(b,.43), h=axis.cross(width).normalize().scale(thickness);
        Vec3 left=mid.subtract(width), right=mid.add(width), high=mid.add(h), low=mid.subtract(h);
        faces.quad(a,left,b,high,mix(color,0xfff5de,.52),alpha,glow);
        faces.quad(a,high,b,right,color,alpha,glow);
        faces.quad(a,right,b,low,mix(color,0x210f18,.55),alpha,false);
        faces.quad(a,low,b,left,mix(color,0x391621,.28),alpha,false);
    }
    static int stone(VaultTreasure weapon) {
        if (weapon==null) return 0xffce62;
        return switch (weapon) {
            case MERODACH -> 0xffbd39;
            case DAINSLEIF -> 0xdd2439;
            case DURANDAL -> 0xb2e3ff;
            case HARPE -> 0x37d8b0;
            case VAJRA -> 0xffdc4c;
            case CALADBOLG -> 0x667ef4;
            default -> VaultMetal.titleColor(weapon);
        };
    }

    static void liquid(VertexConsumer out,Vec3 origin,Vec3 x,Vec3 y,double age,double flight,
                       double phase,double alpha) {
        double front=flight<0 ? .49*ramp(age,1.5,14.5) : .51+.49*ramp(flight,0,7.5);
        double flash=Math.exp(-Math.abs(flight-.27)*1.65);
        int color=(int)(alpha*255)<<24 | (int)(phase*255)<<16 | (int)(flash*255)<<8 | (int)(front*255);
        for (int i=0;i<4;i++) {
            int u=(i==0 || i==3)?-1:1, v=i<2?-1:1;
            out.addVertex((float)(origin.x+u*x.x+v*y.x),(float)(origin.y+u*x.y+v*y.y),
                    (float)(origin.z+u*x.z+v*y.z)).setUv(u,v).setColor(color);
        }
    }

    static double gateRadius(VaultPattern.Shot s,double age,double flight,double fade,double distance) {
        double rise=(age+.2)/(s.sky()?10:s.flank()?5:7.4);
        double flash=Math.exp(-Math.abs(flight-.27)*1.65);
        double pulse=ramp(rise,0,1)*(1+.14*Math.exp(-Math.pow((rise-1.02)/.4,2))+.18*flash);
        int i=s.slot();
        boolean lead=s.sky() && i<VaultPattern.SKY_FIRST+8;
        double scale=lead?.82+.37*VaultPattern.noise(i+39):i<4?.72+.15*VaultPattern.noise(i+39):1.13+.59*VaultPattern.noise(i+84);
        return scale*pulse*Math.sqrt((1-ramp(flight,1.4,8))*fade)*ramp(distance,.48,1.64);
    }
    static double emerge(VaultPattern.Shot s,double age) {
        return s.ready()*(s.sky()?ramp(age,2.35,10.35):ramp(age,1,5));
    }

    static double charge(double age,double flight) {
        return ramp(age,1,9)*(1-ramp(flight,.12,2.34));
    }
    static double blast(double flight) {
        return ramp(flight,-.25,.47)*(1-ramp(flight,.47,3.8));
    }
    private static Vec3 polar(Vec3 x,Vec3 y,double a) {
        return x.scale(Math.cos(a)).add(y.scale(Math.sin(a)));
    }
    // Broken, curling lips instead of an opaque surround. The scroll lifts out of the
    // very same plane on which the liquid shader draws its travelling highlights.
    void gate(Vec3 center,Vec3 normal,Vec3 tangent,double r,double age,double flight,
              double alpha,VaultTreasure weapon,boolean fine) {
        if (r<.002 || alpha<.01) return;
        Vec3 bitangent=normal.cross(tangent);
        double charge=charge(age,flight), kick=blast(flight);
        int jewel=stone(weapon);
        Vec3 z=normal.scale(r);
        double phase=age*.075-.25*charge+.095*kick;
        int n=fine?15:9;
        for (int j=0;j<(fine?6:3);j++) {
            Vec3 prev=null, root=null, gleam=null;
            double k=VaultPattern.noise(115+j);
            double start=2.40*j+phase*(j%2==0?1:-.7);
            double swell=(.31*phase+.618*j)%1;
            double radius=.37+.48*swell;
            double gain=alpha*Math.sin(swell*Math.PI);
            for(int i=0;i<=n;i++) {
                double t=i/(double)n, a=start+t*(1.16+k*1.64);
                double curl=Math.sin(t*Math.PI);
                double ripple=Math.sin(a*5.7-age*.44+j);
                Vec3 ray=polar(tangent,bitangent,a);
                Vec3 foot=center.add(ray.scale(r*(radius-.09*t+.022*ripple)));
                double rise=curl*(.047+.073*k+.04*ripple+.14*kick);
                Vec3 lip=foot.add(z.scale(rise)).add(ray.scale(.035*r*curl));
                Vec3 glint=lip.add(ray.scale(r*(.013+.016*k)*curl));
                if (i>0) {
                    faces.quad(root,foot,lip,prev,mix(0xae4407,0xffc339,.52+.36*ripple),
                            gain*(.21+.33*curl),false);
                    faces.quad(prev,lip,glint,gleam,mix(jewel,0xfff5ab,.69+.29*ripple),
                            gain*(.42+.51*curl),true);
                }
                prev=lip; root=foot; gleam=glint;
            }
        }
        // Bright foil stripped off the lip, initially outwards then dragged along the bore.
        if (flight>0 && flight<7.6) {
            for (int i=0;i<(fine?20:6);i++) {
                double q=VaultPattern.noise(93+i), t=flight-q*1.08;
                if (t<0) continue;
                var u=polar(tangent,bitangent,2.4*i+phase);
                var drift=u.scale(.12+.06*q).add(normal.scale(.26+.32*q));
                Vec3 p=center.add(u.scale(.66*r)).add(drift.scale(r*t/(1+.15*t))).add(0,-.013*r*t*t,0);
                Vec3 axis=drift.add(0,-.045*t,0).normalize();
                cut(p,p.add(axis.scale(r*(.06+.12*q))),axis.cross(u).normalize().scale(r*.014),r*.008,
                        i%3==1?jewel:LIGHT,alpha*(1-ramp(t,1.7,6.45)),i%3!=0);
            }
        }
    }

    void wake(Vec3 tip,Vec3 direction,double length,double space,double flight,double gain,VaultTreasure w) {
        double tail=Math.min(1.9,space-length);
        if (w==null || tail<.05 || gain<=.006 || flight<0) return;
        Vec3 x=VaultPattern.tangent(direction),y=direction.cross(x);
        var pommel=tip.subtract(direction.scale(length*.91));
        for (int j=0;j<3;j++) {
            Vec3 a=pommel,b=pommel;
            for (int i=1;i<=7;i++) {
                double q=i/7.;
                Vec3 ray=polar(x,y,j*2.094-.29*flight+q*1.56);
                Vec3 mid=pommel.subtract(direction.scale(tail*q)).add(ray.scale(.117*Math.sin(q*2.4)));
                Vec3 half=direction.cross(ray).scale(.042*Math.sin(q*Math.PI));
                Vec3 c=mid.add(half),d=mid.subtract(half);
                faces.quad(a,b,c,d,j==0?LIGHT:stone(w),gain*.63*(1-q),true);
                a=d; b=c;
            }
        }
    }

    static double contactTick(VaultTreasure w) {
        return VaultMotion.contact(w);
    }

    // One short material response on an acknowledged full hit. No response on a miss or block.
    void strike(VaultTreasure w,Vec3 center,Vec3 incoming,double age,double gain) {
        double t=age-contactTick(w);
        if (t<0 || t>7.8 || gain<.01 || incoming.lengthSqr()<.5) return;
        Vec3 side=VaultPattern.tangent(incoming),up=side.cross(incoming);
        var family=VaultMotion.family(w);
        boolean thrust=family==VaultMotion.Family.SHAFT, hammer=family==VaultMotion.Family.HEAD;
        Vec3 path=hammer?up.reverse():thrust?incoming:side.subtract(up.scale(.38)).normalize();
        var x=thrust?side:incoming.cross(path).normalize();
        int tint=stone(w);
        double hot=gain*(1-ramp(t,.48,2.1)), travel=ramp(t,0,1.74);
        var base=center.subtract(incoming.scale(.052));
        for(int i=0;i<10;i++) {
            double q=VaultPattern.noise(i+47),dt=t-.45*q;
            if(dt<0) continue;
            Vec3 ray=polar(side,up,i*2.40);
            Vec3 v=thrust?ray.scale(.11).subtract(path.scale(.27+.12*q)):
                    hammer?ray.scale(.23).add(0,-.06,0).subtract(incoming.scale(.09)):
                    path.scale(.16+.13*q).add(ray.scale(.081)).subtract(incoming.scale(.045));
            Vec3 chip=base.add(v.scale(dt/(1+.19*dt))).add(0,-.019*dt*dt,0);
            Vec3 width=v.cross(ray).normalize().scale(.014+.018*q);
            cut(chip,chip.add(v.add(0,-.053*dt,0).scale(.73)),width,.014,
                    i%3==0?tint:LIGHT,gain*(1-ramp(t,1.25+q,5.7+q)),i%3!=0);
        }
        // The target's front face hides a flat decal at grazing angles. Throw a fold of
        // hot metal back from the wound; each family pushes a different volume of air.
        double fan=gain*(1-ramp(t,.8,5.5));
        for(int i=0;i<(hammer?7:thrust?3:5);i++) {
            double q=VaultPattern.noise(371+i);
            Vec3 ray=polar(side,up,i*2.399);
            Vec3 dir=hammer?ray.subtract(up.scale(.73)).subtract(incoming.scale(.55)):
                    thrust?incoming.reverse().add(ray.scale(.14+i*.08)):
                    path.scale(i%2==0?1:-1).subtract(incoming.scale(.29+.25*q)).add(up.scale(q*.24));
            double span=.24+(.49+.51*q)*ramp(t,-.23,2.85);
            Vec3 tail=base.add(dir.scale(span*ramp(t,.46,4.4)));
            Vec3 tip=base.add(dir.scale(span));
            Vec3 width=dir.cross(incoming).normalize().scale(.034+.046*q);
            cut(tail,tip,width,.028,tint,fan*.87,true);
            cut(tail,tip,width.scale(.29),.043,LIGHT,fan,true);
        }
        var tail=base.subtract(path.scale(hammer?.37:.49));
        var tip=base.add(path.scale(.23+.46*travel));
        cut(tail,tip,x.scale(hammer?.105:.067),.043,LIGHT,hot,true);
        cut(base.subtract(x.scale(.28)),base.add(x.scale(.28)),path.scale(.042),.045,tint,hot,true);
        if (hammer) {
            for(int i=0;i<4;i++) {
                Vec3 ray=polar(side,up,.28+i*1.57);
                cut(base.add(ray.scale(.11)),base.add(ray.scale(.17+.38*travel)),
                        incoming.cross(ray).scale(.051),.032,0xffb836,hot*.9,true);
            }
        }
    }

    static Vec3 ricochet(Vec3 incoming,Vec3 normal) {
        return incoming.subtract(normal.scale(2*incoming.dot(normal))).normalize();
    }
    static double echo(double t) { return ramp(t,1.2,3.8)*(1-ramp(t,4.2,11)); }

    void collision(Vec3 p,Vec3 incoming,Vec3 normal,double age,double size,double alpha,boolean block,
                   VaultTreasure w) {
        if (age<0 || age>11 || size<.02 || alpha<=.006) return;
        var bounce=ricochet(incoming,normal);
        Vec3 x=VaultPattern.tangent(normal),y=normal.cross(x);
        int stone=stone(w);
        int count=w==null?6:15;
        double energy=1-ramp(age,.15,2.4);
        for(int i=0;i<count;i++) {
            double n=VaultPattern.noise(47+i*17),t=age-.62*n;
            var ray=polar(x,y,2.40*i+.14);
            if (t>=0) {
                Vec3 velocity=bounce.scale(.19+.16*n).add(ray.scale(.06+.21*n)).add(normal.scale(.046));
                Vec3 d=velocity.scale(t/(1+.12*t)).add(0,-.014*t*t,0);
                if (block && d.dot(normal)<0) d=d.subtract(normal.scale(1.32*d.dot(normal)));
                Vec3 tip=p.add(d.scale(size));
                Vec3 dir=velocity.add(0,-.034*t,0).normalize();
                Vec3 edge=dir.cross(ray).normalize().scale(.013*size*(1.3+n));
                cut(tip,tip.add(dir.scale(size*(.05+.2*n)/(1+.25*t))),edge,size*.012,
                        i%4==1?stone:LIGHT,alpha*(1-ramp(t,2.2,7.2)),i%3!=2);
            }
            // Delayed low relief remains on the actual collision plane. No screen-space disc.
            if (block && i%2==0) {
                Vec3 u=p.add(ray.scale(size*.042));
                Vec3 v=p.add(ray.scale(size*(.17+.32*n)*ramp(age,0,2.4)));
                cut(u,v,normal.cross(ray).scale(size*.022),.017*size,DARK,alpha*echo(age),false);
                cut(u.add(normal.scale(.014)),v.add(normal.scale(.014)),normal.cross(ray).scale(size*.007),
                        size*.006,stone,alpha*echo(age)*.87,true);
            }
        }
        if (energy>0) {
            cut(p.subtract(x.scale(size*.53)),p.add(x.scale(size*.53)),y.scale(.046*size),.06*size,LIGHT,energy*alpha,true);
            cut(p.subtract(y.scale(size*.25)),p.add(y.scale(size*.25)),x.scale(.07*size),.04*size,stone,energy*alpha,true);
        }
    }

    // Success and consumption are separate server events. A blocked shot only gets collision().
    void mark(VaultTreasure w,Vec3 center,Vec3 vector,double t,boolean spent,double gain) {
        if (t<0 || t>15) return;
        int stone=stone(w);
        double a=gain*ramp(t,-.4,.55)*(1-ramp(t,spent?2:6,spent?8:15));
        if (a<.006) return;
        Vec3 axis=vector.normalize();
        if (axis.lengthSqr()<.5) axis=new Vec3(0,0,1);
        Vec3 x=VaultPattern.tangent(axis),y=axis.cross(x);
        double lift=ramp(t,0,2.6), scatter=spent?ramp(t,0,6):0;
        Vec3 p=center;
        switch (w.trait()) {
            case SUNDER -> {
                // Two opposing notched blades separate at the point of the crossing.
                for (int sign:new int[]{1,-1}) {
                    Vec3 offset=x.scale(sign*(.07+.48*scatter)).subtract(axis.scale(.30+.11*lift));
                    Vec3 dir=y.add(x.scale(.77*sign)).add(axis.scale(.39*sign));
                    Vec3 joint=p.add(offset).add(dir.scale(.055));
                    cut(joint,joint.add(dir.scale(.36*lift)),x.scale(.066),.04,stone,a,false);
                    cut(p.add(offset),p.add(offset).subtract(dir.scale(.34)),x.scale(.035),.025,LIGHT,a,true);
                    cut(joint.subtract(x.scale(.12)),joint.add(x.scale(.12)),y.scale(.018),.018,GOLD,a,true);
                }
            }
            case REVENGE, PIERCE -> {
                // A barbed red return travels to its owner. A thrust carries a single broad point.
                boolean blood=w==VaultTreasure.DAINSLEIF;
                Vec3 d=vector.scale(Math.min(1,3.6/Math.max(.01,vector.length())));
                for(int i=0;i<(blood?8:3);i++) {
                    double u=ramp(t-i*.53,0,blood?8:3);
                    Vec3 knot=p.add(d.scale(u)).add(0,(blood?.33:.08)*Math.sin(u*Math.PI),0);
                    cut(knot.subtract(axis.scale(.26)),knot.add(axis.scale(.13)),x.scale(.056),.05,
                            blood?0x9f0b29:0x86d9f9,a*(1-u*.72),i%3==0);
                    if (blood) cut(knot,knot.add(y.scale(.115)).subtract(axis.scale(.14)),x.scale(.026),.026,0xf52446,a,true);
                }
            }
            case BRACE -> {
                for (int i=-2;i<=2;i++) {
                    Vec3 base=p.add(x.scale(i*(.155+.105*scatter))).add(axis.scale(.33-.04*i*i));
                    Vec3 top=base.add(0,(.67-.098*Math.abs(i))*lift*(1-scatter),0);
                    cut(base,top,x.scale(.081),.052,0x476689,a,false);
                    cut(base.subtract(axis.scale(.05)),top.subtract(axis.scale(.05)),x.scale(.025),.018,stone,a,true);
                }
            }
            case SEVER -> {
                for(int i=0;i<11;i++) {
                    double q=i/10., angle=-1.33+2.7*q;
                    Vec3 u=x.scale(Math.sin(angle)).add(y.scale(Math.cos(angle)));
                    Vec3 v=y.scale(-Math.sin(angle)).add(x.scale(Math.cos(angle)));
                    Vec3 lip=p.add(u.scale(.39+.38*scatter)).add(0,-.21,0);
                    cut(lip.subtract(v.scale(.08)),lip.add(v.scale(.08)),u.scale(.067*(1-q)+.009),.034,
                            i%3==0?LIGHT:stone,a*ramp(lift,q-.35,q+.04),true);
                }
            }
            case SPARK -> {
                p=p.subtract(axis.scale(.32));
                for(int i=0;i<5;i++) {
                    Vec3 arm=polar(x,y,i*1.257+.19);
                    Vec3 joint=p.add(arm.scale(.27*lift)).add(axis.scale(.145));
                    Vec3 tip=p.add(arm.scale(.51*lift)).add(axis.scale(-.13+.09*Math.sin(t*2.4+i)));
                    cut(p,joint,axis.cross(arm).scale(.065),.044,0xe17a1c,a,false);
                    cut(joint,tip,axis.cross(arm).scale(.032),.032,LIGHT,a*(.7+.29*Math.cos(i+t*2.6)),true);
                }
            }
            case FALL -> {
                for(int i=0;i<10;i++) {
                    double u=(i+t*.53)*.58;
                    Vec3 at=p.add(x.scale(Math.cos(u)*.32)).add(axis.scale(Math.sin(u)*.29)).add(0,.87-i*.133-t*.056,0);
                    cut(at.add(0,.17,0),at.add(0,-.34,0),x.scale(.065),.055,i%2==0?stone:0xee9bbe,a,i%2==0);
                }
            }
            default -> {
                for(int i=0;i<7;i++) {
                    Vec3 ray=polar(x,y,i*.898);
                    Vec3 to=switch (w.trait()) {
                        case PUSH -> axis.scale(.49).add(ray.scale(.22));
                        case SPEED -> axis.scale(-.61).add(x.scale(.09*i-.27));
                        case WEAKEN -> ray.scale(.24).add(0,-.38,0);
                        case SLOW -> new Vec3(Math.cos(i*.898)*.45,.2,Math.sin(i*.898)*.45);
                        default -> ray.scale(.52);
                    };
                    cut(p.add(to.scale(.23)),p.add(to.scale(lift)),to.cross(UP).normalize().scale(.045),.035,stone,a,i%2==0);
                }
            }
        }
    }
}
