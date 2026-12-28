package dev.cleavetime.client;

import dev.cleavetime.gaebolg.GaeBolgSignal.Result;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.GaeBolgStance.Frame;
import static dev.cleavetime.client.GaeBolgStance.ramp;

/** Deterministic, camera-relative world geometry. No entities, random per-frame particles or damage. */
final class GaeBolgScar {
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int DARK=0x200e2a, TRENCH=0x490f2a, RED=0xd81639, ROSE=0xff5952,
            AMBER=0xffb26f, HOT=0xffe6c4, SILVER=0xe5f3ff;
    private static int alpha(double v) { return (int)(255*Math.clamp(v,0,1)); }
    private static double seed(int n) { return SwordLight.seed(n+197); }

    static void draw(RitualMesh m,Frame f,Vec3 camera,Vec3 contact,Vec3 hand,double skin,
                     boolean victimView,boolean low) {
        Vec3 point=contact.subtract(camera), grip=hand.subtract(camera);
        if (point.lengthSqr()>48*48) return;
        var normal=point.reverse().normalize();
        var toHand=grip.subtract(point).normalize();
        if (normal.lengthSqr()<.01) normal=toHand;
        Vec3 right=new Vec3(normal.z,0,-normal.x).normalize();
        if(right.lengthSqr()<.01) right=new Vec3(1,0,0);
        Vec3 up=normal.cross(right);
        Vec3 pin=point.add(normal.scale(f.result()==Result.WARD?.046:skin));
        double t=f.ms();
        switch(f.result()) {
            case HIT -> {
                if(!victimView) wound(m,pin,right,up,normal,toHand,t,low);
                if(t>106 && t<645) reverse(m,victimView?point:pin,grip,f,low,victimView);
            }
            case WARD -> ward(m,pin,toHand,t,low);
            case LUCK -> {
                if(!victimView) {
                    corners(m,pin,right,up,normal,f,low);
                    glance(m,point,grip,t,low);
                }
            }
            default -> {
                if(!victimView) corners(m,pin,right,up,normal,f,low);
            }
        }
    }

    private static Vec3 ray(Vec3 r,Vec3 u,double a) { return r.scale(Math.cos(a)).add(u.scale(Math.sin(a))); }
    // Each thorn has a black back, two unequal cutting faces and a hot ridge. A single
    // taper would read as a particle streak from the side, especially on a bright floor.
    static void spine(RitualMesh m,Vec3 from,Vec3 to,Vec3 plane,double start,double end,double light,boolean low) {
        Vec3 axis=to.subtract(from);
        if(light<.008 || axis.lengthSqr()<.000002) return;
        var wide=axis.cross(plane).normalize();
        if(wide.lengthSqr()<.10) wide=axis.cross(from).normalize();
        var bevel=wide.cross(axis).normalize();
        var a=from.add(wide.scale(start)); var b=from.subtract(wide.scale(start*.85));
        var c=to.add(wide.scale(end)); var d=to.subtract(wide.scale(end*.85));
        var ridge=from.add(bevel.scale(.73*start)); var nose=to.add(bevel.scale(.73*end));
        var back=from.subtract(bevel.scale(.63*start)); var tail=to.subtract(bevel.scale(.63*end));
        int alpha=alpha(light);
        m.quad(a,c,nose,ridge,0x940a30,alpha);
        m.quad(ridge,nose,d,b,0x350923,alpha);
        m.quad(a,back,tail,c,0x270a28,alpha);
        m.quad(b,d,tail,back,0xb80b32,alpha);
        m.quad(a,c,c.lerp(nose,.25),a.lerp(ridge,.25),0xff613f,alpha);
        m.quad(b,d,d.lerp(tail,.21),b.lerp(back,.21),0xff193a,alpha);
        m.shaft(ridge,nose,start*.88,end*.88,0xff2641,alpha,alpha);
        m.shaft(a,c,start*.39,end*.39,0xffbb78,alpha,alpha);
        if(!low) {
            m.shaft(from,to,start*4.9,end*4.9,0xe40d3d,alpha(.47*light),alpha(.42*light));
            m.shaft(a,c,start*1.62,end*1.62,0xff361e,alpha(.82*light),alpha(.69*light));
        }
    }

    private static void barb(RitualMesh m,Vec3 root,Vec3 elbow,Vec3 point,Vec3 plane,
                             double width,double progress,double light,boolean low) {
        if(progress<.005 || width<.001 || light<.01) return;
        double first=ramp(progress,0,.44),last=ramp(progress,.28,1);
        var mid=root.lerp(elbow,first);
        spine(m,root,mid,plane,width*.92,width*first,light,low);
        if (last<=0)return;
        var tip=mid.lerp(point,last);
        spine(m,mid,tip,plane,width,.0005,light,low);
        if(!low) {
            var fork=elbow.lerp(point,.22).add(elbow.subtract(root).scale(.64*last));
            spine(m,elbow,elbow.lerp(fork,last),plane,width*.56,0,light*.95,true);
        }
    }

    // A skewed, broken fissure with an exposed black interior. It never closes into a reticle.
    private static void wound(RitualMesh m,Vec3 p,Vec3 r,Vec3 u,Vec3 n,Vec3 back,double t,boolean low) {
        double life=1-ramp(t,484,762);
        if(life<.001)return;
        double pop=1-ramp(t,63,220), spread=.55+.45*ramp(t,0,58);
        double depth=life*spread*(.79+.21*pop);
        Vec3 axis=r.scale(.50).add(u.scale(.866)), side=r.scale(.866).subtract(u.scale(.50));
        var top=p.add(axis.scale(.412*depth)).add(n.scale(.073));
        var bottom=p.subtract(axis.scale(.534*depth)).add(n.scale(.061));
        var center=p.subtract(back.scale(.038)).add(n.scale(.012));
        for(int s:new int[]{1,-1}) {
            var lip=p.add(side.scale(s*depth*(s>0?.152:.119))).add(n.scale(.101));
            var rim=lip.add(side.scale(s*.073*depth)).add(n.scale(.028));
            var high=top.add(axis.scale(s>0?.23*depth:0)).add(side.scale(.058*depth*s));
            var lowTip=bottom.add(axis.scale(s<0?-.24*depth:0)).subtract(side.scale(.07*depth*s));
            m.quad(center,top,lip,bottom,s>0?0x260621:0x13091c,alpha(life));
            m.quad(lip,top,high,rim,s>0?0xf32a38:0x800a2d,alpha(life));
            m.quad(rim,lowTip,bottom,lip,s>0?0x6e0b2d:0xe32143,alpha(life));
            m.haze(lip,top,top.add(side.scale(.27*s)),lip.add(side.scale(.34*s)),0xc20936,alpha(.61*life),0);
            m.haze(lip,bottom,bottom.add(side.scale(.22*s)),lip.add(side.scale(.28*s)),0xe50a2e,alpha(.53*life),0);
            m.shaft(lip,high,.082,.006,0xff5c32,alpha(life),alpha(life*.48));
            m.shaft(lip,lowTip,.071,.002,0xff2747,alpha(life),alpha(life*.34));
        }
        // A deep velvet notch and hairline of hot metal remain distinct against the damage tint.
        var a=p.add(side.scale(.054)).add(n.scale(.132));
        var k=p.add(axis.scale(.24*depth)).add(n.scale(.09));
        var z=p.subtract(axis.scale(.27*depth)).add(n.scale(.12));
        m.quad(k,a,z,a.subtract(side.scale(.067*depth)),0x09071a,alpha(life));
        m.shaft(a,k,.046,.002,0xffdfb6,alpha(life),alpha(.78*life));
        var cut=a.lerp(z,.73);
        m.shaft(a,cut,.023,.004,0xff9949,alpha(life),alpha(.68*life));
        // The largest two fangs break the far silhouette. Unequal, split tips are visible edge-on.
        var away=back.reverse();
        double bloom=(.6+.4*spread)*(1-ramp(t,235,544)*.66)*life;
        // End-on views otherwise put all three tines across the face. Fan the high one
        // away from the grip and leave the center of the notch open for the return path.
        double endOn=ramp(back.dot(n),.84,.985);
        Vec3 fan=r.scale(endOn*Math.clamp(back.dot(r)*8,-1,1));
        Vec3 blade=away.scale(.74).add(u.scale(.54-.24*endOn)).subtract(fan.scale(.81)).normalize();
        var shoulder=p.add(blade.scale(.46*bloom)).add(n.scale(.065));
        barb(m,p,shoulder,p.add(blade.scale(1.05*bloom)).add(u.scale(.28*bloom)),n,.111*bloom,1,life,low);
        barb(m,p,p.add(away.scale(.39*bloom)).add(u.scale(-.13*bloom)),
                p.add(away.scale(.82*bloom)).subtract(u.scale(.49*bloom)),n,.089*bloom,spread,life,low);
        barb(m,p,p.add(u.scale(.33*bloom)).add(back.scale(.16*bloom)),
                p.add(u.scale((.67-.27*endOn)*bloom)).add(fan.scale(.38*bloom)).subtract(back.scale(.068*bloom)),n,.073*bloom,spread,life,low);
        if(pop>.01)for(int i=0;i<(low?6:14);i++) {
            double angle=2.4*i+.81;
            var dir=ray(r,u,angle).scale(.33+.58*seed(i+71)).subtract(back.scale(.13+.36*seed(i+81)));
            var wing=ray(r,u,angle+1.57).scale(.024+.06*seed(i+63));
            var joint=p.add(dir.scale(.16)).add(n.scale(.057));
            var end=p.add(dir.scale(.48+spread*.71));
            m.haze(joint.subtract(wing),joint.add(wing),end,end,i%3==0?0xffb558:0xb40730,alpha(pop*.77),0);
            if((i&1)==1)m.shaft(joint,end,.027,.002,HOT,alpha(pop),0);
        }
        if(t<451) fragments(m,p,r,u,away,t,low?5:15,RED,AMBER,false);
    }

    private record Bark(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 seam,double w) {}

    private static Vec3 wood(Vec3 root,Vec3 delta,Vec3 cross,Vec3 fan,double height,double q) {
        double s=Math.sin(q*Math.PI);
        double lift=s*(.52+.26*Math.sin(q*11.7-.50)+.063*Math.sin(21*q))*(1-ramp(q,.42,.80))-.22*s*ramp(q,.54,.91);
        double side=s*(.19*Math.sin(q*8.1-.50)-.13);
        return root.add(delta.scale(q)).add(0,lift*height,0).add(cross.scale(side*height))
                .add(fan.scale(s*height*(1-ramp(q,.48,.88))));
    }

    // Grow a branching silhouette back to the loaded palm. Only then can the physical
    // shoulder drive through it. Compress the boughs into the haft as it reaches the wound.
    private static void reverse(RitualMesh m,Vec3 root,Vec3 grip,Frame f,boolean low,boolean eyes) {
        double t=f.ms(),head=GaeBolgStance.trail(t),tail=ramp(t,429,558);
        double tension=1-ramp(t,354,446),power=1-ramp(t,394,563);
        Vec3 delta=grip.subtract(root);
        double length=delta.length();
        if(length<.22 || head<=tail || power<=.01) return;
        var axis=delta.normalize();
        var cross=axis.cross(UP).normalize();
        if(cross.lengthSqr()<.1)cross=new Vec3(1,0,0);
        double mass=Math.clamp(length/3.2,.53,1.12),height=tension*mass;
        var right=root.cross(UP).normalize();
        double endOn=ramp(-axis.dot(root.normalize()),.84,.985);
        Vec3 fan=right.scale(.47*endOn*Math.clamp(axis.dot(right)*8,-1,1)).add(0,-.16*endOn,0);
        delta=delta.scale(1-.47*ramp(t,375,472));
        int count=low?19:30;
        Bark last=null;
        // Continuous cross sections belong to the curve, never to a single segment. They
        // share both lips, so no light leaks or square seams appear at a change of tangent.
        for(int i=0;i<=count;i++) {
            double q=tail+(head-tail)*i/count;
            var p=wood(root,delta,cross,fan,height,q);
            var tangent=wood(root,delta,cross,fan,height,q+.004).subtract(wood(root,delta,cross,fan,height,q-.004));
            var plane=cross.add(UP.scale(.23*Math.sin(q*10+.3)));
            var wide=tangent.cross(plane).normalize();
            var face=tangent.cross(wide).normalize();
            double taper=(1-.98*ramp(q,head-.155,head))*(1-.58*ramp(q,.55,.88));
            double width=(.018+.058*tension)*power*(.82+.18*Math.cos(q*27))
                    *taper*(1-.87*ramp(t,375,464)*ramp(q,.5,.76));
            var bark=new Bark(p.add(wide.scale(width)),p.add(face.scale(width*.72)),
                    p.subtract(wide.scale(width*.87)),p.subtract(face.scale(width*.74)),
                    p.add(wide.scale(width*.32)).add(face.scale(width*.57)),width);
            if(last!=null && (!eyes || q>.22)){
                int a=alpha(power);
                m.quad(last.a,bark.a,bark.b,last.b,0x360923,a);
                m.quad(last.b,bark.b,bark.c,last.c,0x750d2f,a);
                m.quad(last.c,bark.c,bark.d,last.d,0x220d26,a);
                m.quad(last.d,bark.d,bark.a,last.a,0x970422,a);
                m.quad(last.a,bark.a,bark.seam,last.seam,0xd31036,a);
                m.shaft(last.b,bark.b,last.w*.69,width*.69,0xff4041,a,a);
                m.shaft(last.a,bark.a,last.w*.58,width*.58,0xffc58c,a,a);
                m.shaft(last.c,bark.c,last.w*.80,width*.80,0xff1a48,a,a);
                if(!low) {
                    m.shaft(last.a,bark.a,last.w*4.5,width*4.5,0xdf0b2d,alpha(.43*power),alpha(.43*power));
                    m.shaft(last.seam,bark.seam,last.w*.24,width*.24,0xffad65,a,a);
                    m.shaft(last.d,bark.d,last.w*.72,width*.72,0xff1f38,a,a);
                }
            }
            last=bark;
        }
        double fold=1-ramp(t,347,453);
        for(int i=0;i<(low?5:8);i++) {
            double q=.061+i*.085;
            double birth=ramp(head,q,q+.115), collapse=1-ramp(tail,q-.07,q+.07);
            if(birth<.001 || collapse<.001 || (eyes && q<.24) || fold<.012)continue;
            var r=wood(root,delta,cross,fan,height,q);
            // The shoulder and face stay visible inside the hooked silhouette.
            double twist=switch(i){case 0->2.5;case 1->.61;case 2->3.65;case 3->-.29;case 4->3.0;case 5->1.00;default->-.95;};
            var lift=ray(UP,cross,twist);
            double span=mass*(.26+.36*seed(i+89))*birth*fold*collapse*(1-.73*ramp(q,.45,.66));
            if(i==1 || i==3)span*=1.52;
            var spur=lift.scale(span);
            var knee=r.add(spur.scale(.44)).add(axis.scale(.05));
            var tip=r.add(spur).subtract(axis.scale(span*(.49+.38*seed(i+40))));
            barb(m,r,knee,tip,cross.add(UP.scale(.33)),(.037+.045*span)*collapse*birth*power*fold,birth,power,low);
            if(!low && i%2==1) {
                var late=knee.add(spur.scale(.41)).add(axis.scale(span*.29));
                spine(m,knee,knee.lerp(late,birth),cross,span*.032,0,power,true);
            }
        }
        // Folds shed splinters. Their path tightens back into the growing wood, then toward the palm.
        for(int j=0;j<(low?6:24);j++) {
            double q=.02+.87*seed(140+j);
            double u=ramp(t,113+q*185,330+q*115);
            if(head<q || u>=1 || (eyes && q<.24))continue;
            var v=ray(cross,UP,2.4*j);
            var anchor=wood(root,delta,cross,fan,height,q+.09*u);
            double reach=(.30+.58*seed(j+3))*(1-u);
            var far=anchor.add(v.scale(reach));
            var tip=far.add(axis.scale(.16*(1-u))).subtract(v.scale(.12*(1-u)));
            var lip=far.add(UP.scale(.038*(1-u)));
            m.quad(far,tip,lip,far,j%3==0?AMBER:ROSE,alpha(1-u));
            if(!low)m.shaft(far,tip,.073,.009,AMBER,alpha(1-u),0);
        }
    }

    private static void fragments(RitualMesh m,Vec3 p,Vec3 r,Vec3 u,Vec3 n,double t,int count,int tint,int core,boolean shield) {
        for(int i=0;i<count;i++) {
            double v=(t-seed(i+20)*24)/(217+206*seed(i+61));
            if(v<0 || v>=1) continue;
            double a=i*2.4+.17;
            var radial=ray(r,u,a);
            var side=ray(r,u,a+1.57);
            double size=(.027+.041*seed(i+6))*(1-v*v);
            var pos=p.add(radial.scale(.12+v*(.32+.51*seed(i+1))))
                    .add(n.scale(shield?.14*Math.sin(v*3.14):.04+v*(.10+.42*seed(i+30))));
            pos=pos.add(0,-v*v*(shield?.21:.58),0);
            var end=pos.add(radial.scale(size*1.45)).add(n.scale(.67*size*Math.sin(i+v*7)));
            var back=pos.subtract(radial.scale(size));
            var rib=pos.add(side.scale(size*.49)).add(n.scale(size*.32));
            var lip=pos.subtract(side.scale(.35*size));
            m.quad(back,end,rib,back,tint,alpha(1-v*v)); m.quad(end,back,lip,end,core,alpha(1-v));
            if (i%3==0) m.shaft(back,end,size*1.9,.002,core,alpha(.58*(1-v)),0);
        }
    }

    private static void ward(RitualMesh m,Vec3 p,Vec3 normal,double t,boolean low) {
        double a=1-ramp(t,157,398);
        if(a<=0) return;
        var r=normal.cross(UP).normalize();
        if(r.lengthSqr()<.1) r=new Vec3(1,0,0);
        var u=r.cross(normal);
        // An intact membrane refuses the first joint. The broken crown stays on the caster's
        // side and kicks out with the lifted point. Nothing grows from the protected chest.
        double strike=1-ramp(t,46,222),snap=ramp(t,72,300);
        var nip=p.add(normal.scale(.032));
        for(int i=0;i<7;i++) {
            double angle=i*Math.PI*2/7+.22;
            var v=ray(r,u,angle);
            var w=ray(r,u,angle+Math.PI*.5);
            double length=(.23+.29*ramp(t,0,154))*(1-.41*ramp(t,157,398));
            var root=nip.add(v.scale(.045));
            var peak=nip.add(v.scale(length*.52)).add(normal.scale(.087*strike));
            var tip=nip.add(v.scale(length));
            var side=nip.add(v.scale(length*.39)).add(w.scale(.106*a));
            m.quad(root,peak,tip,side,0x563584,alpha(a*.71));
            m.haze(root,peak,tip,tip.add(w.scale(-.17)),0xee8bde,alpha(.63*a),0);
            m.shaft(root,peak,.053,.017,0xffcdf6,alpha(a),alpha(a*.46));
        }
        if (a>.012 && p.lengthSqr()>.16) {
            var plane=r.add(u.scale(.32));
            double catchPoint=.69+.31*ramp(t,0,75);
            for(int s:new int[]{-1,1}) {
                var edge=u.scale(s).add(r.scale(.32*s));
                var base=nip.add(normal.scale(.09+.42*snap)).add(edge.scale(.033+.32*snap))
                        .add(0,-.46*snap*snap,0);
                var knee=base.add(normal.scale((s<0?.29:.19)*catchPoint)).add(edge.scale(.206*a));
                var tip=knee.add(normal.scale((s<0?.31:.24)*a)).add(edge.scale(s<0?.24*a:.34*a));
                barb(m,base,knee,tip,plane,.099*a,1,a,low);
                if (!low) {
                    var shard=base.lerp(knee,.33).add(edge.scale(.37*a));
                    spine(m,base,shard,plane,.051*a,0,a,true);
                }
                m.shaft(nip,base,.08*strike,.018,0xffc197,alpha(strike),0);
            }
            if(strike>0)spine(m,nip,nip.add(normal.scale(.34*strike)),r,.115*strike,.016,strike,low);
        }
        fragments(m,nip,r,u,normal,t,low?4:11,0x560d2c,0xf39969,true);
    }

    // A deflected point breaks up beyond the shoulder. No planted wound or
    // path towards the caster. Audio follows the same bend even at low detail.
    static Vec3 glance(Vec3 at,Vec3 hand,double ms) {
        Vec3 outside=hand.subtract(at).cross(UP).normalize();
        double turn=ramp(ms,0,106),sweep=ramp(ms,88,353);
        return at.add(outside.scale(.149+.244*turn+.82*sweep)).add(0,.37*turn+.19*sweep,0);
    }
    private static void glance(RitualMesh m,Vec3 at,Vec3 hand,double t,boolean low) {
        double light=ramp(t,0,42)*(1-ramp(t,164,342));
        if(light<.01 || at.lengthSqr()<.42)return;
        Vec3 head=glance(at,hand,t);
        for(int j=1;j<=4;j++) {
            Vec3 back=glance(at,hand,t-24*j);
            spine(m,head,back,at.normalize(),.034*light*(5-j)/4,.034*light*(4-j)/4,light,true);
            m.shaft(head,back,.036*light,.022*light,AMBER,alpha(light),alpha(.63*light));
            head=back;
        }
        if(!low)m.spark(glance(at,hand,t),.15*light,HOT,alpha(.84*light));
    }

    private static void corners(RitualMesh m,Vec3 p,Vec3 r,Vec3 u,Vec3 n,Frame f,boolean low) {
        boolean luck=f.result()==Result.LUCK,draw=f.result()==Result.DRAW;
        double v=draw?0:ramp(f.ms(),0,357), a=1-v;
        double gap=.258-.126*ramp(f.age(),0,12)+.23*v;
        if(a<=0)return;
        for (int s:new int[]{1,-1}) {
            Vec3 anchor=p.add(r.scale(gap*s)).add(u.scale(.126*s+(luck?.41:-.45)*v*v));
            Vec3 x=ray(r,u,1.16*v*s).scale(-s),y=ray(r,u,1.16*v*s+Math.PI*.5).scale(-s);
            int tint=luck?0xffc356:draw?SILVER:0xb1b1c1;
            for (int j=0;j<2;j++) {
                Vec3 d=j==0?x:y,inner=j==0?y:x;
                var top=anchor.add(d.scale(.124*a));
                var inset=anchor.add(inner.scale(.028*a)).add(d.scale(.026*a));
                m.quad(anchor,top,top.add(inner.scale(.009)),inset,tint,alpha(a));
                m.quad(anchor,top,anchor.add(n.scale(.025)),anchor,draw?0x7296b6:0x554379,alpha(a));
                m.shaft(anchor,top,.045,.006,tint,alpha(.59*a),0);
            }
        }
        if(!draw && !low) fragments(m,p,r,u,n,f.ms(),5,luck?AMBER:0x8293ac,luck?HOT:SILVER,true);
    }

    static void foot(RitualMesh m,Frame f,Vec3 plant,Vec3 forward,boolean low) {
        double t=f.ms()-365;
        if(f.result()!=Result.HIT || t<0 || t>=295) return;
        var across=forward.cross(UP);
        double fade=1-ramp(t,29,295);
        for(int i=0;i<(low?3:9);i++) {
            var ray=forward.scale(.49+.44*seed(i)).add(across.scale((i%2==0?-1:1)*(.16+.55*seed(i+11))));
            var mid=plant.add(ray.scale(.04+.81*ramp(t,0,236)));
            var tip=mid.add(ray.scale(.25*fade));
            var side=across.scale(.042*fade);
            m.haze(mid.subtract(side),mid.add(side),tip,tip,0xd98658,alpha(fade*.65),0);
            if(!low) m.shaft(mid,tip,.056*fade,.008,0xffab77,alpha(.72*fade),0);
            double v=Math.clamp(t/(155+111*seed(33+i)),0,1);
            var rock=mid.add(0,.015+1.19*v*(1-v),0);
            if(v<1) {
                var ledge=rock.add(side); var top=rock.add(0,.052*fade,0);
                var lip=rock.subtract(side);
                m.quad(lip,top,ledge,rock.add(0,-.025,0),i%3==0?0xe99860:0x533735,alpha(fade));
                m.quad(lip,top,ledge,rock,i%3==0?0xffedac:0xc4957f,alpha(fade));
            }
        }
    }
}
