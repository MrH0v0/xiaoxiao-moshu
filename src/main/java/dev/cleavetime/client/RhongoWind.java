package dev.cleavetime.client;

import static dev.cleavetime.client.RhongoStance.ease;

import dev.cleavetime.rhongo.LanceMove;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.world.phys.Vec3;

/** Time-parametric particles in the existing depth-tested world pass. No persistent emitters. */
final class RhongoWind {
    private static final double TAU=2*Math.PI;
    private static final int MINT=0x66ffdc, BLUE=0x48bbfa, GOLD=0xffbb42, PEARL=0xfff9ca;
    private static final Vec3 UP=new Vec3(0,1,0);
    private RhongoWind() {}

    private static double hash(int seed) {
        double x=Math.sin(seed*12.983+17.371)*43758.54;
        return x-Math.floor(x);
    }
    private static Vec3 rim(Vec3 p,Vec3 x,Vec3 y,double a,double r) {
        return p.add(x.scale(Math.cos(a)*r)).add(y.scale(Math.sin(a)*r));
    }
    private static void chip(RitualMesh mesh,Vec3 p,Vec3 delta,double size,int color,double life) {
        if (life<.02) return;
        Vec3 tail=p.subtract(delta);
        mesh.line(tail,p,size,color,(int)(220*life));
        mesh.shaft(tail,p,size*.25,size*4,color,0,(int)(237*life));
        mesh.spark(p,size*1.48,color,(int)(171*life));
    }

    static void stroke(RitualMesh m,Vec3 root,Vec3 ground,RhongoSignal stroke,RhongoSignal.Contact contact,
                       Vec3 camera,double age,double now,boolean firstPerson) {
        var move=stroke.move();
        boolean charge=move==LanceMove.CHARGE, extra=move==LanceMove.EXTRA;
        boolean close=root.lengthSqr()<34*34;
        Vec3 facing=stroke.facing();
        Vec3 right=facing.cross(UP).normalize();
        if (right.lengthSqr()<.1) right=new Vec3(1,0,0);
        Vec3 front=UP.cross(right);
        if (close && ground!=null) {
            double delay=(extra?move.last():move.tick(0))-.48;
            if (!extra || contact==null || !contact.blocked())
                step(m,ground,front,right,age-delay);
            if (extra) step(m,ground,front,right,age-move.tick(0)+.48);
        }
        boolean gold=stroke.manifested();
        if (extra && close && (contact==null || !contact.blocked() || contact.beat()==4))
            chamber(m,root,facing,right,age-move.last(),gold,firstPerson);
        for (int i=0;i<(charge?1:move.count());i++) {
            if (contact!=null && contact.blocked() && i>contact.beat()) break;
            double t=age-move.tick(i);
            boolean fin=extra && i==4, side=i==0 && (move==LanceMove.LEFT || move==LanceMove.RIGHT);
            if(t< (extra?-2.4:-1.1) || t>(charge?8:fin?7:4.9)) continue;
            Vec3 dir=facing.yRot((float)Math.toRadians(move.yaw(i)));
            Vec3 x=right.yRot((float)Math.toRadians(move.yaw(i))),y=x.cross(dir).normalize();
            boolean clipped=contact!=null && (charge || contact.beat()==i);
            Vec3 end=clipped?contact.at().subtract(camera):root.add(dir.scale(move.reach(i)));
            if (extra && !fin && i!=2) {
                if (close) sweep(m,root,facing,i,t,clipped?root.distanceTo(end):move.reach(i),
                        clipped && contact.blocked(),gold,firstPerson);
                continue;
            }
            if(t< -1.1) continue;
            double travel=RhongoStance.ease((t+1.14)/1.14);
            Vec3 tip=root.lerp(end,.4+.6*travel);
            double fade=1-RhongoStance.ease((t-(charge && !clipped?4:.35))/(fin?6.4:4.1));
            // In the wielder's view the blade already traces the near half. Keep the
            // distant pulse at the target and clear it before the next draw starts.
            if (firstPerson && !side && !charge) {
                fade*=RhongoStance.ease((t+.68)/.63)*(1-RhongoStance.ease((t-.16)/.94));
                if (fade<.01) continue;
            }
            double size=fin?1.55:move==LanceMove.HEAVY || charge?1.18:side?.82:.75;
            int color=gold?0xffa739:extra || move==LanceMove.HEAVY?GOLD:side?BLUE:MINT;
            double from=firstPerson && !side?.61+.19*(1-fade):.18+.46*(1-fade);
            Vec3 base=root.lerp(tip,from).add(x.scale(.16*fade)).add(0,-.20*fade,0);
            m.shaft(base,tip,size*.62,size*.18,color,0,(int)(197*fade));
            m.shaft(base.lerp(tip,.28),tip,.021,size*.097,PEARL,0,(int)(252*fade));
            if (!close) continue;
            if (side) arc(m,root,front,right,move==LanceMove.LEFT?-1:1,fade,t,gold);
            if ((fin || gold) && t>=-.91 && (!clipped || !contact.blocked()))
                furrow(m,base,tip,x,y,dir,t,fade,fin,gold);
            for (int k=0;k<(fin?4:2);k++) {
                Vec3 last=base;
                for(int j=1;j<=10;j++) {
                    double f=j*.1;
                    double a=k*TAU/(fin?4:2)+f*5.5-t*.51;
                    Vec3 p=rim(base.lerp(tip,f),x,y,a,size*(.18+.24*Math.max(0,t*.33))*Math.sin(f*Math.PI));
                    int rgb=k%2==0?color:PEARL;
                    m.shaft(last,p,.095*size,.126*size,rgb,(int)(156*fade),(int)(180*fade));
                    last=p;
                }
            }
            // Splinters accelerate down the extension of the point.
            for(int k=0;k<(fin?36:13);k++) {
                double d=hash(k+79*i),f=Math.min(.98,.08+.64*d+Math.max(t,0)*.11);
                double a=2.4*k+.53*t;
                double r=size*(.12+.27*hash(k+7)+.095*Math.max(0,t));
                Vec3 p=rim(base.lerp(tip,f),x,y,a,r);
                chip(m,p,dir.scale(.05+.24*hash(k+6)),(.012+.016*d)*size,k%3==1?PEARL:color,fade*travel);
            }
        }
        if (contact!=null && now>=contact.tick() && now-contact.tick()<8) {
            Vec3 hit=contact.at().subtract(camera);
            Vec3 dir=facing.yRot((float)Math.toRadians(move.yaw(contact.beat())));
            Vec3 x=right.yRot((float)Math.toRadians(move.yaw(contact.beat())));
            int beat=contact.beat();
            Vec3 tangent=null;
            if (extra && (beat==0 || beat==1 || beat==3)) {
                double frame=move.tick(beat);
                tangent=new RhongoFlourish(frame+.119).direction(facing)
                        .subtract(new RhongoFlourish(frame-.119).direction(facing)).normalize();
            }
            burst(m,hit,dir,x,now-contact.tick(),contact.blocked(),extra && beat==4,close,gold,tangent);
        }
    }

    /** Wrap the cutting edge, not the entire reach. Never extend a stopped cut past the contact. */
    // Air reverses into the chamber during the long fifth draw. It clears
    // just before the thrust and never advances along an untested attack ray.
    private static void chamber(RitualMesh m,Vec3 root,Vec3 forward,Vec3 right,double t,boolean gold,boolean eyes) {
        if(t<=-6.35 || t>=-.26)return;
        Vec3 up=right.cross(forward).normalize();
        double crush=RhongoStance.pulse(t,-2.48,3.87,.58,1.64);
        int color=gold?GOLD:MINT;
        for(int j=0;j<23;j++) {
            double a=2.4*j+.25*t,e=hash(j*7);
            double u=(e+.139*(t+6.36))%1;
            double d=1-u;
            double tube=(eyes?.13:.06)+(.36+.58*hash(j+45))*d*d;
            Vec3 p=root.add(forward.scale((eyes?1.05:.41)+d*(.76+.87*e)));
            Vec3 point=rim(p,right,up,a,tube);
            Vec3 tail=rim(p.add(forward.scale(.21+.314*u)),right,up,a-.13,tube+.104);
            double load=crush*Math.sin(Math.PI*u);
            m.shaft(tail,point,.001,.06*load,j%5==4?PEARL:color,0,(int)(226*load));
            if(j%4==1)m.spark(point,.086*load,PEARL,(int)(208*load));
        }
    }

    private static void furrow(RitualMesh m,Vec3 start,Vec3 tip,Vec3 right,Vec3 up,Vec3 dir,
                               double t,double fade,boolean last,boolean gold) {
        // Compressed on the firing axis, expanding outwards only behind the
        // tip. Sheared roots give alternating thin and broad passing ridges.
        if(fade<=.005 || tip.distanceToSqr(start)<.11)return;
        int count=last?7:4;
        double strength=fade*ease((t+.93)/.81);
        for(int j=0;j<count;j++) {
            double bias=hash(j+8);
            double phase=j*2.4-.45*t+.32*bias;
            double span=(.41+.46*bias)*strength*(last?1:.54);
            int color=j%3==0?PEARL:gold?0xff982a:GOLD;
            Vec3 prev=start,edge=start;
            for(int q=1;q<=12;q++) {
                double u=q/12.;
                double l=span*Math.sin(Math.PI*u)*(.97-.48*u);
                double a=phase+u*(3.89+2.29*bias);
                Vec3 spine=start.lerp(tip,u);
                Vec3 p=rim(spine,right,up,a,l);
                Vec3 lip=spine.lerp(p,.43+.24*bias);
                double lit=strength*Math.sin(Math.PI*u);
                m.gleam(prev,p,lip,edge,color,(int)(116*lit),0);
                m.shaft(prev,p,.046*lit,.036*lit,PEARL,(int)(193*lit),(int)(204*lit));
                if (q==3 || q==6) {
                    Vec3 flake=spine.lerp(p,1.36);
                    chip(m,flake,dir.scale(.21+.27*bias),.014+.01*bias,color,lit);
                }
                prev=p;edge=lip;
            }
        }
    }

    private static void sweep(RitualMesh mesh,Vec3 root,Vec3 facing,int beat,double t,double reach,
                              boolean blocked,boolean gold,boolean eyes) {
        double end=blocked?Math.min(0,t):Math.min(t,beat==3?1.54:1.33);
        double start=Math.max(beat==1?-2.42:-1.89,t-(beat==3?3.46:2.81));
        if (start>=end) return;
        double fade=(1-ease((t-.57)/(beat==3?3.57:2.55)))*(eyes?.46:1);
        Vec3 last=null, lip=null;
        for (int j=0;j<=18;j++) {
            double u=j/18.,time=start+(end-start)*u;
            var arc=new RhongoFlourish(LanceMove.EXTRA.tick(beat)+time);
            Vec3 dir=arc.direction(facing);
            var outer=root.add(dir.scale(reach*(1-.037*time*time)));
            double weight=fade*Math.sin(Math.PI*u*.87);
            var inner=root.lerp(outer,1-(beat==3?.41:.29)*weight);
            if (last!=null) {
                int shade=gold?(beat==1?0xffeb8c:beat==3?0xff5326:0xffb526)
                        :beat==1?0x4ad7ff:beat==3?0xf76534:0xffb332;
                mesh.haze(last,outer,inner,lip,shade,(int)(184*weight),0);
                mesh.shaft(last,outer,.48,.54,shade,(int)(87*weight),(int)(145*weight));
                mesh.shaft(last.lerp(lip,.21),outer.lerp(inner,.21),.045,.07,PEARL,
                        (int)(161*weight),(int)(202*weight));
                if (weight>.14) mesh.line(last,outer,.039*weight,PEARL,(int)(247*weight));
                mesh.gleam(last,outer,inner,lip,shade,(int)(141*weight),0);
                if(j%2==1) {
                    // Shards peel off along the tangent with a different
                    // launch time at every point on the cutting edge.
                    double dt=Math.max(0,t-time),seed=hash(j+41*beat);
                    Vec3 tangent=outer.subtract(last).normalize();
                    Vec3 travel=tangent.scale(.19+.39*seed).add(dir.scale(.13+seed*.21));
                    Vec3 p=outer.add(travel.scale(dt*.62)).add(0,-dt*dt*.047,0);
                    chip(mesh,p,travel.scale(.22+.66*seed),.014+.023*seed,j%4==1?PEARL:shade,weight);
                }
            }
            lip=inner;
            last=outer;
        }
    }

    private static void step(RitualMesh m,Vec3 foot,Vec3 forward,Vec3 side,double age) {
        if (age<0 || age>6) return;
        double t=age/6;
        for(int k=0;k<13;k++) {
            double a=hash(k)*2.8-1.4;
            Vec3 run=forward.scale(-Math.cos(a)).add(side.scale(Math.sin(a)));
            Vec3 p=foot.add(run.scale(.075+(1.6-t)*t*(.53+hash(k+17))))
                    .add(0,.038+(.44+hash(k+8))*t*(1-t),0);
            if (k%5==0) chip(m,p,run.scale(.065),.026,MINT,.75*(1-t));
            else m.line(p,p.add(run.scale(.054+.058*hash(k+2))),.033+hash(k+13)*.031,
                    k%2==0?0xb49980:0xe0cfac,(int)(197*(1-t)));
        }
    }

    private static void arc(RitualMesh m,Vec3 root,Vec3 front,Vec3 right,int sign,double fade,double t,boolean gold) {
        Vec3 last=root.add(front.scale(1.2)).add(0,-.5,0);
        for (int i=1;i<=14;i++) {
            double u=i/14., a=1.31*u*sign;
            Vec3 p=rim(root,front,right,a,1.2+u*.77+.06*t).add(0,-.53+.59*u,0);
            m.shaft(last,p,.18*u,.23*u,gold?GOLD:BLUE,(int)(183*fade),(int)(205*fade));
            m.line(last,p,.031,gold?PEARL:MINT,(int)(232*fade));
            last=p;
        }
    }

    private static void burst(RitualMesh m,Vec3 p,Vec3 dir,Vec3 x,double age,boolean block,
                              boolean end,boolean near,boolean gold,Vec3 tangent) {
        Vec3 y=x.cross(dir).normalize();
        double t=age/8, f=1-t;
        double scale=block?.63:end?1.42:1;
        int color=block?0xff883c:end || gold?GOLD:MINT;
        // Offset towards the source, keeping the flare on the visible side of a wall or shield.
        p=p.subtract(dir.scale(.055));
        m.spark(p,.68*scale*f,color,(int)(194*f*f));
        if (!near) return;
        Vec3 kick=tangent!=null?tangent:x.scale(.73).add(y.scale(.68));
        Vec3 back=dir.scale(-1);
        // Two broken crescents and a short cutting flash, pitched towards the incoming weapon.
        double r=scale*(.08+.93*RhongoStance.ease(age/5.6));
        for(int j=0;j<2;j++) {
            double angle=.48+j*3.57+.33*t;
            Vec3 center=p.add(back.scale(.19*r));
            Vec3 last=rim(center,x,y,angle,r);
            for(int i=1;i<=9;i++) {
                double u=i/9.;
                Vec3 point=rim(center,x,y,angle+u*(j==0?1.82:.91),r*(1-u*.12));
                m.shaft(last,point,.126*(1-u),.104*(1-u),color,(int)(201*f*f),(int)(212*f*f));
                last=point;
            }
        }
        if (age<2.5) {
            double snap=1-age/2.5;
            m.shaft(p,p.add(kick.scale(scale*1.16)),.156,.002,PEARL,(int)(250*snap),0);
            m.shaft(p,p.subtract(kick.scale(scale*.54)),.092,.001,color,(int)(234*snap),0);
            m.shaft(p,p.add(back.scale(scale*1.45)),.21,.032,color,(int)(231*snap),0);
        }
        for (int i=0;i<(block?16:end?43:28);i++) {
            double seed=hash(i+57), energy=hash(i+109);
            boolean flake=i%5==0, skim=i%3==1;
            double life=flake?7.9:skim?2.45+2.1*seed:4.3+3.4*seed;
            double tau=age/life;
            if (tau>=1) continue;
            double a=(i%4==0?3.74:.78)+(seed-.5)*(skim?1.3:3.8);
            Vec3 path=rim(Vec3.ZERO,x,y,a,.2+.94*energy).add(back.scale(.31+(skim?1.12:.57)*hash(i+27)));
            if(tangent!=null) path=path.scale(.58).add(tangent.scale(.51+.68*seed));
            double run=scale*(.04+.57*energy+(flake?.51:1.08)*tau*(2-tau));
            double fall=flake?1.24:skim?.12:.61;
            Vec3 point=p.add(path.scale(run)).add(0,-fall*tau*tau,0);
            double size=(flake?.036:skim?.012:.018)*(.62+energy);
            double trail=(flake?.043:skim?.52:.23)*(.39+.9*seed)*(1-.66*tau);
            Vec3 delta=path.scale(trail).add(0,-.135*fall*tau,0);
            chip(m,point,delta,size,flake?GOLD:skim?PEARL:color,(1-tau)*(.59+.38*energy));
        }
    }

    /** The incomplete invocation is a single axial discharge. Its two edges meet on the locked support. */
    // Two turns drawn off the bore under tension. The outer arc crests first,
    // then the gold edges draw back to a single point while the low front leaves.
    private static Vec3 recoilArc(Vec3 seat,Vec3 side,Vec3 forward,double r,double h,
                                  double angle,double lean,double shift) {
        double y=Math.sin(angle);
        double x=Math.cos(angle);
        double arc=r*(1+.061*Math.sin(2*angle+shift));
        return seat.add(side.scale(arc*(x+lean*y)))
                .add(forward.scale(arc*(.39*y-.48*lean*x+.17*Math.sin(shift))))
                .add(0,h*y,0);
    }

    static void scatter(RitualMesh m,Vec3 ground,Vec3 side,double age,int ceiling,double rim,boolean near,Vec3 rear,double squeeze) {
        if (age<0 || age>=24) return;
        final int gold=0xffbe24, light=0xffd756;
        Vec3 forward=UP.cross(side).normalize();
        Vec3 seat=ground.add(0,.16,0);
        double height=Math.min(.43*rim,ceiling-.74);
        double opening=1-Math.exp(-.58*age);
        double pinch=1-.94*ease((age-6.7)/12.8);
        double focus=1-ease((age-13.2)/8.4);
        double radius=rim*(.073+.222*opening)*pinch;
        double distance=ground.length();
        double gain=.28+.72*ease(distance/Math.max(1,rim*.53));
        double pulse=Math.exp(-age*.29);
        // Low, fast contact shear. Its broad halo collapses within three ticks.
        double reach=radius*(.98+.81*pulse);
        Vec3 heart=seat.add(0,Math.min(.147*radius,height*.54),0);
        if(focus>0) {
            for(int sign:new int[]{-1,1}) {
                Vec3 edge=heart.add(side.scale(sign*reach)).add(forward.scale(-.06*reach));
                double opacity=focus*gain;
                m.shaft(heart,edge,reach*(.24+.27*pulse),.05,gold,(int)(128*opacity),0);
                m.shaft(heart,edge,.127*reach,.026,light,(int)(176*opacity),0);
            }
            m.spark(heart,.68*radius,gold,(int)(147*focus*gain));
            m.spark(heart,.21*radius,0xfffdeb,(int)(236*focus*gain));
        }
        // The turns have a common centre and different orbital planes. The
        // ground and intervening walls naturally occlude their lower halves.
        int steps=near?52:40;
        for(int b=0;b<3;b++) {
            double start=b*.91;
            double v=age-start;
            if(v<=0 || v>=17.8) continue;
            double trail=ease(v/1.04)*(1-ease((v-10.2)/7.6))*gain;
            double spread=(1-Math.exp(-v*.58))*(1-.89*ease((v-4.4)/12.4));
            double r=rim*(.46-.081*b)*spread;
            double h=height*(.78-.12*b)*spread;
            double shift=.226*v+b*2.087;
            double lean=(b==0?.41:b==1?-.54:.11)+.16*Math.sin(shift);
            Vec3 pivot=seat.add(forward.scale((b-1)*.21*r)).add(0,.038*h,0);
            Vec3 last=null;
            for (int j=0;j<=steps;j++) {
                double u=(double)j/steps;
                double a=(u*1.23-.117)*Math.PI;
                Vec3 p=recoilArc(pivot,side,forward,r,h,a,lean,shift);
                double brightness=.14+.86*Math.pow(.5+.5*Math.cos(3.1*a-2.1*shift),3);
                double k=brightness*trail*ease(u/.102)*ease((1-u)/.081);
                if (last!=null && k>.012) {
                    double weight=(b==0?.031:.022)*r*(.49+brightness);
                    m.shaft(last,p,weight*3.8,weight*3.8,gold,(int)(68*k),(int)(68*k));
                    m.shaft(last,p,weight,weight,light,(int)(232*k),(int)(232*k));
                    if(brightness>.36)m.shaft(last,p,weight*.25,weight*.25,PEARL,(int)(183*k),(int)(183*k));
                }
                last=p;
            }
        }
        // A level pressure ring sweeps the floor only once. Leave wide gaps
        // between the tapered tips, with no tall fire wall at the outer edge.
        if(age<14) {
            double f=1-Math.pow(1-Math.min(age/11.,1),1.74);
            double w=rim*f, opacity=ease(age/.91)*(1-ease((age-7)/7))*gain;
            for(int arc=0;arc<13;arc++) {
                double angle=(arc+.023*age)*TAU/13;
                double span=TAU/13*(.71+.27*hash(arc+21));
                Vec3 center=seat.add(0,.013*w+.0021*w*Math.sin(angle*3+age*.28),0);
                Vec3 last=null;
                for(int j=0;j<=7;j++) {
                    double u=j/7.,a=angle+span*u;
                    Vec3 p=RhongoEffects.rimPoint(center,w*(1+.007*Math.sin(3*a+.51*age)),a,0,rear,squeeze);
                    if(last!=null) {
                        double k=Math.sin((j-.5)*Math.PI/7)*opacity;
                        m.shaft(last,p,w*.028,.027*w,gold,(int)(96*k),(int)(96*k));
                        m.shaft(last,p,w*.007,.006*w,PEARL,(int)(211*k),(int)(211*k));
                    }
                    last=p;
                }
            }
        }
        // Comet tails turn inward as the hot centre contracts. Use the
        // preceding point on the same orbit, including on oblique slopes.
        for(int i=0;i<(near?83:57);i++) {
            double q=hash(i+109),k=hash(i+1031),h=hash(i+367);
            double v=(age-1.6*q)/(12.3+9.8*k);
            if (v<=0 || v>=1) continue;
            double alpha=ease(v/.14)*(1-ease((v-.66)/.34))*gain;
            Vec3 tail=null;
            for(int j=0;j<4;j++) {
                double u=Math.max(0,v-(3-j)*(.013+.011*q));
                double a=i*2.39996+u*(1.86+1.57*q);
                double swell=Math.pow(Math.sin(Math.PI*u),.72);
                double r=rim*(.12+.34*h)*swell;
                Vec3 tip=rim(seat,side,forward,a,r)
                        .add(0,height*(.08+.789*q)*swell*(.44+.56*u),0);
                if(tail!=null) {
                    double size=(.0022+.0048*k)*rim*j/3;
                    m.shaft(tail,tip,size*.48,size,i%3==0?PEARL:gold,(int)(alpha*(j-1)*59),(int)(alpha*j*75));
                }
                tail=tip;
            }
            if(i%5==0)m.spark(tail,rim*(.005+.011*q),light,(int)(184*alpha));
        }
    }
}
