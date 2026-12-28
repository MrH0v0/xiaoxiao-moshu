package dev.cleavetime.client;

import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.GaeBolgAir.*;
import static dev.cleavetime.client.GaeBolgStance.ramp;
import static dev.cleavetime.client.SwordLight.alpha;
import static dev.cleavetime.client.SwordLight.seed;
import static dev.cleavetime.gaebolg.GaeBolgSignal.Result;

/** Low running wind follows the heel. Only the over-shoulder draw raises it to eye level. */
final class GaeBolgPressure {
    private GaeBolgPressure() {}

    static void gather(RitualMesh m,Player actor,Vec3 eye,double age,float partial,boolean low,double fadeOut,boolean first) {
        var f=GaeBolgStance.overhand(Result.DRAW,age,-1);
        double drive=f.stored(),lift=f.hoist(),wind=fadeOut*f.wind()*(first?.46:1);
        if(wind<.004)return;
        int hand=actor.getMainArm()==HumanoidArm.RIGHT?1:-1;
        Vec3 feet=actor.getPosition(partial).subtract(eye);
        Vec3 aim=actor.getViewVector(partial);
        Vec3 side=transverse(aim);
        Vec3 forward=UP.cross(side);
        Vec3 up=side.cross(aim);
        side=side.scale(hand);
        boolean onFoot=actor.onGround() && !actor.isSwimming() && !actor.isPassenger() && !actor.isFallFlying();
        double pulse=.5+.5*Math.sin(age*.354);
        double swell=.69+.31*pulse;
        double liftOff=lift;
        double peak=4*ramp(age,183,219)*(1-ramp(age,183,219));
        var shoulder=feet.add(0,(actor.isCrouching()?1.30:1.65)-.92*(1-lift),0);
        double onset=wind*(.45+.55*lift);
        var root=shoulder.add(side.scale(.55)).add(aim.scale(.7)).add(up.scale(.15));
        double rim=ramp(root.length(),.35,1.16);
        Vec3 anchor=shoulder.add(0,.24*(1-lift),0);
        if(!first)wash(m,root,.68+drive*.43,.33+drive*.26,0x990119,onset*rim*(45+29*pulse));
        if(!first && !low && onset>.11) {
            var glow=shoulder.add(aim.scale(1.33)).add(side.scale(.95)).add(up.scale(.66));
            wash(m,glow,1.26+1.1*drive,1.27,0x8d0614,onset*rim*(18+34*swell));
            var cloud=up.scale(.98*wind);
            GaeBolgVapor.roll(m,root.add(side.scale(.76)),side.scale(1.26).subtract(aim.scale(.87)),cloud,false,0xef1621,0x8e0615,81*wind*rim);
        }
        // A wake slips past the raised elbow as the throw locks. It is rooted out
        // at the arm, leaving the centre sightline and the free hand clear.
        double along=Math.abs(aim.dot(shoulder.normalize()));
        double own=first?0:1-ramp(shoulder.length(),.22,.93);
        double lock=f.brace()*drive*wind*rim*(.15+.85*Math.max(own,along*along));
        if(!first && lock>.02) {
            var above=shoulder.add(aim.scale(.73)).add(side.scale(1.17)).add(up.scale(.44+.16*Math.sin(age*.16)));
            var width=side.scale(1.29).subtract(aim.scale(2.39)).add(up.scale(.16));
            var high=up.scale(.97).add(side.scale(.16));
            wash(m,above,1.94,1.17,0xba021b,83*lock);
            GaeBolgVapor.roll(m,above,width,high,false,0x8e0717,0xda051d,(89+64*pulse)*lock);
            var from=above.subtract(width.scale(.73)).add(up.scale(.12*Math.sin(age*.147)));
            var to=above.add(width.scale(.91)).add(up.scale(.34+.22*Math.cos(age*.224)));
            var roll=high.scale(.60+.24*pulse);
            GaeBolgVapor.fold(m,from.subtract(roll),to.subtract(roll),to.add(roll),from.add(roll),
                    0,1,0xff4d28,0xffc0a3,156*lock,233*lock);
        }
        if(onFoot) {
            var toe=feet.add(forward.scale(.24)).add(0,.058,0);
            // The rear boot bites while the spear rises. Keep this gust below the shin.
            if(age>5 && age<21) {
                float yaw=net.minecraft.util.Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot);
                var heel=feet.add(f.contact(false,hand,yaw,actor.getScale())).add(0,.05,0);
                double load=ramp(age,5,10)*(1-ramp(age,13,21))*fadeOut*(1-ramp(f.heel(),0,.35));
                var edge=heel.subtract(forward.scale(.34+1.24*ramp(age,5,20))).add(0,.10*load,0);
                m.haze(heel,heel.add(0,.13*load,0),edge,edge,0x932323,alpha(131*load),0);
                m.shaft(heel,edge,.044,.004,0xff6c39,alpha(212*load),0);
            }
            double shade=wind*(.57+.33*swell);
            falloff(m,toe,side.scale(.94+drive*1.19),forward.scale(2.5+drive*2.4),0x61091c,186*shade);
            for(int i=0;i<(low?4:10);i++) {
                double phase=age*(.041+.019*seed(93+i))+seed(i+464);
                double u=phase-Math.floor(phase);
                double value=wind*4*u*(1-u);
                int sign=(i&1)==0?-1:1;
                double bank=sign*(.39+seed(171+i)*1.55);
                var head=toe.add(forward.scale(2.66-5.46*u)).add(side.scale(bank*(1-.4*u)))
                        .add(0,.09+u*u*.37*drive,0);
                var tail=head.add(forward.scale(.39+2.05*drive)).add(side.scale(.19*bank));
                var wing=side.scale(-bank*.22*value).add(0,.05*value,0);
                if(i%3==0 && !low)clinker(m,head,forward,.056*value,12*u,value,false);
                else {
                    m.haze(head,tail,tail.add(wing.scale(.16)),head.add(wing),0xa9071b,alpha(182*value),0);
                    m.shaft(head,tail,.031,.001,0xff492e,alpha(211*value),0);
                }
            }
        }
        // The wind is a shear layer against the shaft. First catch the heel and the
        // point, then spread over the rear shoulder. No object is sent towards the target.
        int count=low?4:7;
        int steps=low?9:15;
        for(int i=0;i<count;i++) {
            boolean close=i<2;
            double speed=.032+seed(i+336)*.026;
            double time=age*speed+seed(262+i);
            double pass=time-Math.floor(time);
            double ease=ramp(pass,0,.19)*(1-ramp(pass,.72,1));
            double phase=seed(68+i)*6.28;
            double crest=wind*(close?.42+.43*swell:ease)*(.85+.15*Math.sin(age*.25+i));
            if(crest<.007)continue;
            double width=(.38+.46*drive)*(.57+.58*seed(111+i))*(1+.19*peak);
            int sign=(i&1)==0?1:-1;
            double bank=close?.64:i==2?1.45:i==3?1.21:.87+1.36*seed(123+i);
            double lobe=close?.18:(i==3 || i==6?-.85:1.21);
            double start=close?1.96:2.96+1.64*drive-4.78*pass;
            double length=close?4.37+drive*1.27:3.04+3.46*drive+1.18*seed(283+i);
            Vec3 last=null,lip=null;
            double opacity=0;
            for(int j=0;j<=steps;j++) {
                double u=(double)j/steps;
                double z=start-u*length;
                double drift=Math.sin(phase+u*4.1+age*.154);
                double bend=Math.sin(phase-u*5.06-age*.108);
                double section=Math.sin(Math.PI*u);
                double x=close?.59+.14*drift+u*(.51*sign+.21*bend)
                        :sign*(bank*(.63+.58*section)+.28*drift+.07);
                double y=close?.27+.16*drift+u*(1.08*sign+.37*bend)
                        :lobe*(.77+.18*section)+.21*drift+(.14+.23*drive)*bend;
                Vec3 point=shoulder.add(aim.scale(z)).add(side.scale(x)).add(up.scale(y*(.39+.61*lift)));
                var wing=up.scale((i==1 || i==3?-1:1)*width*(.16+.66*section)*(.81+.20*drift))
                        .add(side.scale(width*section*(.47*sign+.28*bend)));
                // Reduce only the near fold when it would pass in front of the
                // gripping hand or the face. Wind on the far side keeps its colour.
                double mask=1;
                if(anchor.lengthSqr()>1 && point.dot(anchor)<anchor.lengthSqr()) {
                    double across=point.cross(anchor).length()/anchor.length();
                    mask=.06+.94*ramp(across,.49,1.46);
                }
                if(first)mask*=ramp(Math.hypot(x,y)-wing.length(),.07,.24+.16*Math.max(z,0));
                double a=crest*(.44+.56*liftOff)*ramp(point.length(),.47,1.18)*section*mask*(close?.65:.76);
                if(last!=null) {
                    GaeBolgVapor.fold(m,last.subtract(lip),point.subtract(wing),point.add(wing),last.add(lip),
                            (double)(j-1)/steps,u,0xff8557,0xffd5b5,opacity*246,a*246);
                    if(!low && (close || i==3)) {
                        // Detached highlights move through the softer wash instead of
                        // outlining both edges with the same hard luminous line.
                        double ripple=seed(105+i)+age*.055-.77*u;
                        double light=.11+.83*Math.pow(.5+.5*Math.sin(ripple*6.28),3);
                        m.shaft(last,point,.17*section,.21*section,0xff2106,alpha(126*opacity*light),alpha(135*a*light));
                    }
                }
                last=point;
                lip=wing;
                opacity=a;
            }
        }
        // Fine hot splinters are short and sparse. No regular orbit or targeting circle.
        for(int i=0;i<(low?9:31);i++) {
            double k=age*(.084+.059*seed(1112+i))+seed(1211+i);
            double u=k-Math.floor(k),v=1-u;
            double across=(i%2==0?-1:1)*(.47+seed(i+223)*2.16);
            var p=shoulder.add(aim.scale(4.41-u*6.89)).add(side.scale(across*(1-.55*u)))
                    .add(up.scale((.5-seed(375+i))*3.1+.27*Math.sin(age*.29+i)));
            double a=onset*4*v*u*ramp(p.length(),.65,1.28);
            if(first)a*=ramp(p.cross(aim).length(),.19,.42+.13*p.length());
            if(a<.03)continue;
            var q=p.add(aim.scale(.59+.58*drive)).add(side.scale(.15*across)).add(up.scale(.09));
            m.shaft(p,q,.043,.001,0xfe502b,alpha(240*a),0);
            if(!low && i%3==2)m.shaft(p,p.lerp(q,.32),.021,.002,0xffc05a,alpha(198*a),0);
        }
    }

    // Two tapered edges peel off the raised shaft in profile. The near end
    // stays outside the back or ahead of the hand, leaving the trunk open.
    private static void slipstream(RitualMesh m,Vec3 origin,Vec3 run,Vec3 side,Vec3 up,
                                   double travel,double fade,double power,boolean low) {
        int n=low?5:9;
        Vec3 last=origin,lip=Vec3.ZERO;
        double previous=0;
        for(int i=1;i<=n;i++) {
            double u=(double)i/n;
            double swell=Math.sin(Math.PI*u);
            var p=origin.add(run.scale((1.82+1.23*power)*u))
                    .add(up.scale((.41*travel-.31)*u+.29*swell)).add(side.scale(.31*u));
            var edge=up.scale(.23*swell*power).add(side.scale(.09*swell));
            double value=swell*fade*(1-.4*u);
            GaeBolgVapor.fold(m,last.subtract(lip),p.subtract(edge),p.add(edge),last.add(lip),
                    (double)(i-1)/n,u,0xff4929,0xffd19c,previous*229,value*229);
            m.shaft(last,p,.049*previous,.049*value,0xff532e,alpha(231*previous),alpha(231*value));
            if(!low)m.shaft(last.add(lip),p.add(edge),.014,.011,0xffd591,alpha(197*previous),alpha(197*value));
            previous=value;last=p;lip=edge;
        }
    }

    static void recoil(RitualMesh m,Vec3 foot,Vec3 lead,Vec3 rear,Vec3 aim,
                       double ms,double drive,boolean low,int hand,boolean first) {
        var side=transverse(aim).scale(hand);
        var run=UP.cross(side).scale(hand);
        var toe=foot.add(lead).add(0,.048,0);
        double power=.54+.46*drive;
        if(!first && ms<398) {
            double push=ramp(ms,0,82)*(1-ramp(ms,103,235));
            var heel=foot.add(rear).add(0,.06,0);
            if(push>.01) {
                // A short wedge pressed into the ground, fading to a single
                // outer point. A few dry chips break away at toe-off.
                var gust=heel.subtract(run.scale(.19+push*.94)).add(0,.087*push,0);
                m.shaft(heel,gust,.041,0,0xff6e39,alpha(179*push),0);
                m.haze(heel,heel.add(0,.135*push,0),gust,gust,0xb43624,alpha(145*push),0);
                double kick=ramp(ms,66,178);
                for(int i=0;i<(low?2:4) && kick>0 && kick<1;i++) {
                    var dir=side.scale((i%2==0?1:-1)*(.16+.13*i)).subtract(run).normalize();
                    double burst=4*kick*(1-kick)*power;
                    var chip=heel.add(dir.scale((.19+.15*i)*kick)).add(0,(.065+.026*i)*burst,0);
                    clinker(m,chip,dir,.076*burst,kick*(2+i),burst,false);
                }
                var shoulder=foot.add(0,1.72,0).add(side.scale(.39)).subtract(run.scale(.48+.42*push));
                slipstream(m,shoulder,run.scale(-1),side,UP,push,push,power,low);
            }
            double travel=ramp(ms,106,395);
            double cast=ramp(ms,106,161)*(1-ramp(ms,190,395));
            if(cast>.01) {
                var palm=foot.add(0,1.61,0).add(aim.scale(.93+1.4*travel)).add(side.scale(.39));
                slipstream(m,palm,aim,side,side.cross(aim).scale(hand),travel,cast,power,low);
            }
        }
        if(ms<122)return;
        double t=ramp(ms,122,576);
        double burn=ramp(ms,122,163)*(1-ramp(ms,167,351))*power;
        if(burn>.01) {
            falloff(m,toe,side.scale(2.35*power),run.scale(3.68*power),0xc8210e,196*burn);
            m.shaft(toe,toe.subtract(run.scale(3.28)),.33,.018,0xfe7629,alpha(205*burn),0);
        }
        for(int i=0;i<(low?7:18);i++) {
            double u=(ms-122-53*seed(323+i))/(254+231*seed(352+i));
            if(u<0 || u>1)continue;
            double bank=(i%2==0?1:-1)*(.14+.84*seed(374+i));
            var dir=side.scale(bank).subtract(run).normalize();
            double angle=Math.PI*u;
            double speed=(1.54+4.32*seed(i+692))*power;
            var p=toe.add(dir.scale(speed*(1-(1-u)*(1-u)))).add(0,(.18+.63*seed(i+493))*Math.sin(angle)*power,0);
            double fade=power*ramp(p.length(),.41,1.)*(1-ramp(u,.47,1));
            if(i%3==0)clinker(m,p,dir,.109*fade,angle*1.62,fade,u<.18);
            else {
                var tail=p.lerp(toe,.71-.26*t);
                var lip=UP.add(side.scale(bank*.41)).scale((.29+u*.7)*fade);
                var mid=p.lerp(tail,.52);
                var crest=mid.add(lip.scale(.43));
                m.haze(mid,crest,p,p,0x612b2a,alpha(157*fade),0);
                m.haze(mid,crest,tail,tail,0x612b2a,alpha(157*fade),0);
                m.haze(mid,mid.add(lip.scale(.15)),p,p,0xc5937b,alpha(134*fade),0);
                m.shaft(p,tail,.022,.061,0xff582b,alpha(208*fade*(1-u)),0);
            }
        }
    }

    // The point outruns a wedge of heated air drawn off the releasing hand. Seen
    // straight down the ray, the offset at the elbow contracts as the lance recedes.
    static void wake(RitualMesh m,Vec3 tip,Vec3 axis,Vec3 side,Vec3 up,
                     double distance,double drive,double ms,int hand,boolean low,boolean first) {
        double reach=Math.min(distance-.53,6.8+9.51*drive);
        if(reach<.05)return;
        double w=.57+.43*drive;
        Vec3 head=tip.subtract(axis.scale(Math.min(.17,reach*.07)));
        Vec3 tail=tip.subtract(axis.scale(reach));
        // Looking down the flight ray, the additive core otherwise sits exactly
        // over the reticle and hides the target. Keep the outer wake in that view.
        if(!first) {
            Vec3 core=head.lerp(tail,.17);
            var plane=axis.cross(head).normalize();
            if(plane.lengthSqr()<.5)plane=up;
            for(int i=-1;i<=1;i+=2) {
                var edge=plane.scale(i*(.17+.14*drive));
                m.haze(head,core,core.add(edge),head,0xbe001c,238,0);
                m.haze(core,tail,tail,core.add(edge),0x76011f,218,0);
            }
            m.shaft(head,core,.036,.72*w,0xff2608,236,218);
            m.shaft(core,tail,.72*w,.015,0xfb1017,212,0);
            m.shaft(head,core,.032,.101*w,0xfff9c6,246,237);
            m.shaft(core,tail,.101*w,.001,0xffb459,235,0);
            wash(m,head,1.08*w,.98*w,0xbd0019,179*w);
            m.spark(head,.58*w,0xff7c21,228);
            m.spark(head,.203*w,0xfff0d2,255);
        }
        double birth=ramp(ms,0,136);
        double pull=(1-ramp(distance,9,22));
        Vec3 elbow=side.scale(hand*.53*pull).add(up.scale(.21*pull));
        int steps=low?7:12;
        for(int n=first?2:0;n<(low?3:6);n++) {
            double f=seed(n+935),g=seed(59+n);
            double span=reach*(.64+.36*f);
            double phi=2.41*n+.09*Math.cos(ms*.031+n);
            boolean close=n<2;
            Vec3 last=head,lip=Vec3.ZERO;
            double previous=0;
            for(int j=1;j<=steps;j++) {
                double u=(double)j/steps;
                double a=phi+(.21+.69*f)*u-.44*birth;
                var radial=side.scale(hand*Math.cos(a)).add(up.scale(Math.sin(a)));
                var tangent=axis.cross(radial).scale(hand);
                double advance=span*u;
                double ripple=Math.sin(ms*.029-4.7*u+n);
                double r=(.032+(.061+g*.18)*advance)*w;
                if(close)r*=.35;
                Vec3 p=head.subtract(axis.scale(advance)).add(radial.scale(r*(1+.17*ripple))).add(elbow.scale(u*u));
                double section=Math.sin(Math.PI*u);
                var thickness=tangent.scale((.039+.42*r+.18*section)*w).add(radial.scale(.18*r));
                double amount=ramp(p.length(),.52,1.42)*section*(.61+.39*w);
                if(first)amount*=.55*ramp(p.cross(axis).length()-thickness.length(),.026*p.length(),.125*p.length());
                GaeBolgVapor.fold(m,last.subtract(lip),p.subtract(thickness),p.add(thickness),last.add(lip),
                        (double)(j-1)/steps,u,0xff755e,0xffeab7,235*previous,235*amount);
                if(close || n==4) {
                    double accent=.31+.69*ripple*ripple;
                    m.shaft(last,p,.19*w,.12*w,0xff2511,alpha(219*previous*accent),alpha(243*amount*accent));
                    if(!low)m.shaft(last,p,.032*w,.021*w,0xffb687,alpha(202*previous),alpha(169*amount));
                }
                previous=amount;
                last=p;lip=thickness;
            }
        }
    }
}
