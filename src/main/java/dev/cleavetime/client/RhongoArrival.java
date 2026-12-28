package dev.cleavetime.client;

import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.RhongoStance.ease;
import static dev.cleavetime.client.RhongoStance.pulse;
import static dev.cleavetime.rhongo.Rhongomyniad.REVEAL;
import static dev.cleavetime.rhongo.Rhongomyniad.STAMP;

/** Two distinct arrivals. All fragments use the interpolated event clock, never the render frame count. */
final class RhongoArrival {
    private static final double TAU=Math.PI*2;
    private static final int ICE=0x6effeb, SKY=0x3899ff, SUN=0xffb324, HOT=0xfff8cd, RED=0xff3226;
    private RhongoArrival() {}

    // A travelling seam leads the metal by a fraction of a tick. The braids
    // closing around it follow the hand even when the player turns mid-catch.
    static void project(HandLight ink,Vec3 grip,Vec3 axis,Vec3 right,boolean eyes,boolean near,
                        double age,double reach) {
        if (age<1 || age>=Rhongomyniad.DRAW) return;
        Vec3 x=right.subtract(axis.scale(right.dot(axis))).normalize();
        Vec3 y=axis.cross(x);
        double light=pulse(age,5,4,6.81,5.76);
        double spread=eyes?1.18:1;
        double lead=.056+.944*ease((age-3.6)/8.42);
        double fold=ease((age-9.7)/5.9);
        double close=pulse(age,12.79,1.67,.14,3.33);
        double pinch=pulse(age,5.86,3.11,.12,3.27);
        Vec3 edge=grip.add(axis.scale(lead*reach));
        ink.stroke(grip,edge,.031*light,.014*light,ICE,.48*light);
        ink.star(edge,(eyes?.162+.426*lead:.22)*light,ICE,light);
        if (pinch>0) ink.star(grip.add(axis.scale(.23)),spread*.208*pinch,SKY,pinch);
        int n=near?19:9;
        for (int j=0;j<(near?5:3);j++) {
            Vec3 last=grip;
            double width=0;
            for (int i=1;i<=n;i++) {
                double f=(double)i/n,t=lead*f;
                double envelope=Math.sin(Math.PI*Math.pow(f,.77));
                double r=spread*envelope*(.18+.11*Math.sin(j*2.4)+.31*(1-fold)+.12*pinch)
                        *(.21+.79*ease(age/5.4))*(1-.69*t);
                double a=j*TAU/(near?5:3)+t*6.58-age*.28;
                Vec3 point=grip.lerp(edge,f).add(x.scale(r*Math.cos(a))).add(y.scale(r*Math.sin(a)));
                double w=(.005+.012*envelope+.017*close)*light;
                ink.stroke(last,point,width,w,j%2==0?ICE:SKY,light*(.40+.38*envelope));
                last=point; width=w;
            }
        }
        // A loose spray enters across the future silhouette, then scatters
        // past the new edge. Ambient glints die before the first thrust.
        for (int j=0;j<(near?73:19);j++) {
            double key=(j*.61803398875)%1;
            double u=(age-1.23-key*6.9)/(5.6+2.36*Math.cos(1.81*j));
            if (u<=0 || u>=1) continue;
            double a=j*2.4-1.79*u;
            double radius=spread*(.38+.41*key+.27*Math.cos(j*7.71));
            double r=radius*(.054+Math.pow(1-u,1.59)+.18*close*u);
            Vec3 side=x.scale(Math.cos(a)).add(y.scale(Math.sin(a)));
            Vec3 q=grip.add(axis.scale(reach*(.06+lead*(.18+.71*key)*(.36+.64*u))));
            Vec3 p=q.add(side.scale(r));
            Vec3 tail=p.add(side.scale(.11*radius*(1-u))).subtract(axis.scale(.02+.34*key*u));
            double alpha=Math.sin(Math.PI*u)*light;
            ink.stroke(tail,p,0,(.007+.013*key)*alpha,j%3==0?0xf4fffb:ICE,.93*alpha);
            if (j%5==1) ink.star(p,.063*alpha,ICE,alpha);
        }
        if (close<=.001) return;
        for (int j=0;j<11;j++) {
            double a=j*2.4;
            double t=(j*.618)%1;
            Vec3 dir=x.scale(Math.cos(a)).add(y.scale(Math.sin(a)));
            Vec3 p=edge.add(dir.scale((.08+.44*t)*fold));
            Vec3 q=p.add(dir.scale((.16+.41*t)*close)).subtract(axis.scale((.1+.53*t)*close));
            ink.stroke(p,q,.029*close,0,ICE,close);
        }
    }

    // At thirteen the projection breaks off in thirteen pieces. Each piece
    // spills out from a different height, hangs, then bends back into the palm.
    private static Vec3 splinter(Vec3 palm,Vec3 x,Vec3 up,Vec3 front,double scale,int i,double t,boolean eyes) {
        double u=(i+.5)/13;
        double away=1-Math.pow(1-Math.min(1,t*1.94),2.63);
        double back=ease((t-.48)/.52);
        double angle=i*2.4+.51*away+.41*t+back*1.32;
        double r=away*(1-back)*(.62+.39*(.5+.5*Math.cos(i*2.76)));
        double h=(-.88+.94*u)*(1-away)+(.14+.65*Math.sin(i*1.82)+.12*t)*away;
        return palm.add(x.scale(scale*r*Math.cos(angle)))
                .add(up.scale(scale*h*(1-back)))
                .add(front.scale(scale*r*(eyes?.25:.73)*Math.sin(angle)));
    }

    static void motes(HandLight ink,Vec3 grip,Vec3 right,Vec3 up,Vec3 front,
                      boolean eyes,boolean near,double age) {
        double t=age-STAMP, dawn=age-REVEAL;
        if (t<0 || dawn>25) return;
        Vec3 palm=eyes?grip.scale(1-.205/-grip.z):grip;
        double d=eyes?-palm.z:1.32;
        if (dawn<0) {
            if (eyes) palm=palm.subtract(right.scale(.044*d)).add(up.scale(.137*d));
            for (int i=0;i<13;i++) {
                double start=1.67+.294*i;
                double end=18.23-2.18*(i*7%13)/13.;
                double f=(t-start)/(end-start);
                if(f<=0 || f>=1) continue;
                double power=pulse(f,.17,.17,.63,.2);
                int c=f>.66?SUN:i%3==2?SKY:ICE;
                Vec3 head=splinter(palm,right,up,front,d,i,f,eyes);
                Vec3 last=head;
                int count=near?7:3;
                for (int j=1;j<=count;j++) {
                    double q=(double)j/count;
                    Vec3 p=splinter(palm,right,up,front,d,i,Math.max(0,f-q*.132),eyes);
                    double w=d*(.005+.008*(1-q))*power;
                    ink.stroke(last,p,w,w*.86,c,power*(1-q*.88));
                    last=p;
                }
                double a=5.14*i+f*(i%2==1?6:-6);
                var tangent=up.scale(Math.cos(a)).add(right.scale(Math.sin(a)));
                Vec3 v=tangent.scale(d*power*(.022+.034*(1-f)));
                ink.stroke(head.subtract(v),head,0,.014*d*power,c,power);
                ink.stroke(head,head.add(v),.014*d*power,0,HOT,power);
                ink.star(head,d*.058*power,c,.81*power);
            }
            return;
        }
        // The impact has a forward edge, a brief streak, then individual
        // tumbling embers. No random re-seeding on neighbouring frames.
        for (int i=0;i<(near?192:31);i++) {
            // A fast outward spray, a cloud torn from the crown and a slower
            // shower returning over the shoulder. No circular wall of dashes.
            double seed=(i*.754877666)%1;
            boolean falling=i%3==0, hot=i%4==1;
            double f=(dawn-(falling?5+8*seed:hot?seed*.91:6.15*seed*seed))
                    /((falling?10:hot?3:6)+(falling?10:hot?6:14)*((i*.618033)%1));
            if (f<=0 || f>=1) continue;
            double a=2.4*i+.47*f*Math.cos(i*1.167);
            double pulse=.5+.5*Math.sin(4.65*i+f*7.13);
            var dir=right.scale(Math.cos(a)).add(up.scale((hot?.48:.86)*Math.sin(a)+.13))
                    .add(front.scale(Math.cos(i*1.363)*(eyes?.12:.51)));
            double velocity=(hot?.83:.29)+1.21*((i*.414213+.31)%1);
            double opacity=ease(f*11)*(1-ease((f-.23)/.77))*(.53+.47*pulse);
            double length=d*(hot?.094+.15*seed:.016+.038*pulse)*(.11+Math.pow(1-f,3));
            double width=d*opacity*((hot?.0026:.0017)+.0037*seed);
            Vec3 p,tail;
            if(falling) {
                p=palm.add(right.scale(d*(1.63*Math.cos(a)+.093*Math.cos(f*11+i))))
                        .add(up.scale(d*(.93-1.99*f*f-.37*seed)))
                        .add(front.scale(d*(.084+.31*Math.sin(a))));
                tail=p.add(up.scale(d*(.01+.108*f*seed))).add(right.scale(-.006*d));
            } else {
                p=palm.add(up.scale(d*(.52*Math.sin(i*1.23)-.13)))
                        .add(dir.scale(d*velocity*(.038+1.42*f-.56*f*f))).subtract(up.scale(d*.69*f*f));
                tail=p.subtract(dir.scale(length)).add(up.scale(length*f));
            }
            ink.stroke(tail,p,0,width,hot?RED:falling?HOT:SUN,opacity);
            if (i%7==0 && near) ink.star(p,width*(eyes?2.9:5),HOT,.76*opacity);
        }
    }

    static void ground(RitualMesh m,Vec3 seat,double age,double scale,boolean eyes) {
        if(age<STAMP) return;
        double time=age-STAMP, dawn=age-REVEAL;
        double hold=pulse(age,REVEAL-3,14,11,19);
        boolean near=seat.lengthSqr()<16*16;
        if (hold>.001) dusk(m,seat,scale,hold,dawn);
        if (near && dawn>=0 && dawn<13) pressureFront(m,seat,scale,dawn);
        double breaking=1-ease(time/7);
        double pull=pulse(dawn,-4.6,11.7,1.4,3.2);
        double gold=pulse(dawn,1.22,1.22,14,11);
        double flare=pulse(dawn,.88,.88,.86,4.86);
        int steps=near?52:26;
        double tide=1-Math.pow(1-Math.min(1,time/6.9),2);
        Vec3 last=null,wave=null;
        for (int i=0;i<=steps;i++) {
            double a=i*TAU/steps;
            var dir=new Vec3(Math.cos(a),0,Math.sin(a));
            var p=seat.add(dir.scale(scale*5.7));
            var crest=seat.add(dir.scale(scale*(.13+3.76*tide))).add(0,.057*scale,0);
            if (i!=0) {
                m.haze(seat,seat,last,p,0x050323,(int)(211*hold),0);
                if (breaking>.01) {
                    m.shaft(wave,crest,.154*scale,.154*scale,ICE,(int)(225*breaking),(int)(225*breaking));
                    m.gleam(crest,wave,seat,seat,SKY,(int)(95*breaking),0);
                }
                if (gold>.001)
                    m.gleam(seat,seat,last,p,0xff762c,(int)(149*gold+92*flare),0);
            }
            last=p; wave=crest;
        }
        // Splits on the floor propagate from the point, then burn backwards
        // with a hot edge. Only the image changes, never a block or entity.
        for (int i=0;i<13;i++) {
            double a=i*2.4;
            double size=scale*(1.37+1.56*((7*i)%13)/13.);
            int n=near?7:4;
            Vec3 prev=seat;
            for (int j=1;j<=n;j++) {
                double f=(double)j/n;
                double angle=a+.097*Math.sin(j*2.51+3.4*i);
                Vec3 q=seat.add(size*f*Math.cos(angle),scale*.012,size*f*Math.sin(angle));
                double inlet=pulse(time,3.3*f,.92,11,5.9);
                double fire=pulse(dawn,1.36*f,.41,7.6,12);
                int power=(int)((.98-.71*f)*255*Math.max(inlet,fire));
                if (power>0) {
                    int tint=fire>.01?SUN:ICE;
                    m.shaft(prev,q,.11*scale,.092*scale,tint,power/4,power/6);
                    m.shaft(prev,q,.018*scale,.008*scale,tint,power,power/2);
                }
                prev=q;
            }
        }
        if (pull>0 || gold>0) {
            for (int i=0;i<(near?129:42);i++) {
                double w=(i*.754877666)%1.;
                boolean rising=dawn<0;
                double lifetime=rising?time-3.1:Math.max(0,dawn-w*7);
                if(lifetime<=0) continue;
                double t=rising?ease(lifetime/(16.9-3.76*w)):ease(lifetime/(16+7*w));
                double radius=scale*(rising?(.61+2.84*w)*(1-t*.96):(.07+.64*w+2.7*t)*(.91+.68*w));
                double a=i*2.4+(rising?.31+1.89*t:-2.86*t);
                double h=rising?.065+t*(1.47+(.12+.76*Math.cos(i))*(1-t)):
                        .072+t*(.74+2.4*w)+.77*Math.sin(t*Math.PI);
                var point=seat.add(radius*Math.cos(a),h*scale,radius*Math.sin(a));
                double power=(rising?pull:gold)*Math.sin(t*Math.PI);
                int alpha=(int)(244*power);
                if (alpha<2) continue;
                double size=scale*(.013+.033*w);
                var offset=new Vec3(Math.sin(a+.18),rising?-.97:-1.83,Math.cos(a)).scale(size);
                m.shaft(point.add(offset.scale(2.1)),point,size*.21,size,rising?SKY:SUN,0,alpha);
                if (i%4==0 && !eyes) m.spark(point,size*1.97,rising?ICE:HOT,alpha);
                if (i%5==1 && near) {
                    Vec3 flat=new Vec3(Math.cos(a),Math.cos(t*8+a),Math.sin(a)).scale(size*.72);
                    m.haze(point.add(offset),point.add(flat),point.subtract(offset),point.subtract(flat),
                            0x271b2b,alpha,alpha/2);
                    m.shaft(point.subtract(offset),point.add(flat),size*.48,size*.21,HOT,alpha,0);
                }
            }
        }
    }

    // The first pressure pulse climbs the far side of the caster as a tree.
    // Its channels are fed bottom-up; only then do the straight rays break out.
    static void corona(RitualMesh m,Vec3 root,double yaw,double scale,double t,boolean hand) {
        double open=ease(t/.93);
        double phase=1-ease((t-2.14)/5.74);
        Vec3 side=new Vec3(1,0,0).yRot((float)-yaw);
        Vec3 back=new Vec3(0,0,-1).yRot((float)-yaw);
        Vec3 rise=new Vec3(0,scale,0);
        if (!hand && phase>.001) {
            Vec3 origin=root.add(back.scale(1.94*scale));
            for(int i=0;i<12;i++) {
                double s=i%2==0?1:-1;
                int lane=i/2;
                double seed=i*2.34;
                double span=.88+.55*lane+.316*Math.cos(1.487*i);
                double h=4.67-.45*lane+.42*Math.sin(i*.71);
                double energy=open*phase*(.68+.32*Math.sin(i*7.82+.061*t));
                if(energy<.01)continue;
                Vec3 p=origin.add(rise.scale(.18));
                for(int j=1;j<=26;j++){
                    double u=open*j/26.;
                    double noise=Math.sin(u*15+seed)*.074+Math.sin(u*40+.46*seed)*.031;
                    double x=s*span*(u*u*u+.062*Math.sin(7*u+seed)*u)+noise*u;
                    double z=.28*Math.pow(u,1.6)+.111*Math.cos(u*8+seed)*u;
                    double y=.18+u*h+.19*Math.cos(u*5+i)*u+.43*noise;
                    Vec3 q=origin.add(rise.scale(y)).add(side.scale(x*scale)).add(back.scale(z*scale));
                    double w=(1.01-u*.89)*(.74+.26*Math.cos(seed))*(.096+.034*Math.cos(24.*u+seed))*scale;
                    int alpha=(int)(energy*201);
                    m.shaft(p,q,w*4.,w*4.,0xf35f64,alpha/3,alpha/3);
                    m.shaft(p,q,w,w*.94,0xffc5bd,alpha,alpha);
                    if(j==16 || j==21) {
                        double shift=.4+.218*Math.sin(i*3.42);
                        Vec3 a=q.add(side.scale(s*scale*shift)).add(rise.scale(.267));
                        Vec3 b=a.add(side.scale(s*scale*.82)).add(rise.scale(.142+.29*Math.cos(i)));
                        m.shaft(q,a,w,w*.62,0xff9c92,alpha,alpha/2);
                        m.shaft(a,b,w*.62,.004,0xff7467,alpha/2,0);
                    }
                    p=q;
                }
            }
        }
        // Grains detach from the tip with a distribution of launch velocities;
        // the fastest ones break the surface first and stay briefly alight.
        int count=hand?57:107;
        for(int i=0;i<count;i++) {
            double seed=(.754877666*i)%1.;
            double time=t-(i*2.4781)%13;
            double life=5.3+6*seed;
            if(time<=0 || time>=life)continue;
            double u=time/life;
            double y=(i%3==0?.084:1.09)+(.72+1.84*seed)*u*(1.96-.83*u);
            double a=i*2.4+u*(.8+1.62*seed);
            double r=(.094+u*(.23+.47*Math.sin(2.69*i)+.54*seed))*scale;
            Vec3 p=root.add(r*Math.cos(a),y*scale,r*Math.sin(a));
            double f=Math.sin(Math.PI*u)*(.59+.41*Math.cos(1.94*i-9.18*u));
            double w=scale*(.0045+.019*seed);
            int l=(int)(f*(hand?153:245));
            m.shaft(p.subtract(rise.scale(.058+.073*seed)),p,w*.21,w,HOT,0,l);
            if(!hand || i%3==0)m.spark(p,w*2.94,SUN,l);
            if(i%6==0)m.spark(p,w*1.42,HOT,l);
        }
    }

    // A shock runs up into the vault, then the dust reaches the viewer.
    // Two fronts have different velocities and drag. The second has no hot core.
    private static void pressureFront(RitualMesh m,Vec3 seat,double scale,double dawn) {
        for (int layer=0;layer<2;layer++) {
            double t=(dawn-.21-1.4*layer)/(7.81+3.32*layer);
            if (t<=0 || t>=1) continue;
            double drift=1-Math.pow(1-t,2.42);
            double power=ease(t/.097)*(1-ease((t-.27)/.73));
            Vec3 prev=null, lip=null, curl=null;
            for (int j=0;j<=72;j++) {
                double a=j*TAU/72;
                double ripple=.67*Math.sin(7*a+1.44*drift)+.36*Math.cos(13*a-3.4*t);
                double radius=scale*(.16+drift*(6.19-1.7*layer+.34*ripple));
                double h=scale*(.033+drift*(.1+.063*ripple+.11*layer));
                var dir=new Vec3(Math.cos(a),0,Math.sin(a));
                Vec3 p=seat.add(dir.scale(radius)).add(0,h,0);
                double edge=scale*drift*(.43+.18*ripple+.23*Math.sin(5*a)+.031*Math.cos(20*a));
                Vec3 q=p.add(dir.scale(.37*edge)).add(0,edge,0);
                Vec3 top=p.subtract(dir.scale(.47*edge)).add(0,(1.41+.84*layer+.61*ripple)*edge,0);
                if(prev!=null) {
                    int v=(int)(power*(169+41*ripple));
                    m.haze(prev,p,q,lip,layer==0?0xff794f:0xffeee0,v/3,v/9);
                    m.haze(lip,q,top,curl,layer==0?0xffc493:0xd1e4ff,v/13,0);
                    m.gleam(prev,p,q,lip,layer==0?0xff342a:0xff9c44,v/3,0);
                    m.shaft(prev,p,.049*scale,.048*scale,HOT,v/2,v/2);

                }
                prev=p;lip=q;curl=top;
            }
        }
    }

    // The air darkens at a distance, leaving the near player, arm and terrain
    // in the light. Use the half behind the caster from each observer's angle
    // so a second player never looks through the near side of the effect.
    private static void dusk(RitualMesh m,Vec3 seat,double s,double hold,double dawn) {
        double yaw=Math.atan2(seat.z,seat.x);
        double flash=pulse(dawn,1,.92,1,9);
        double arc=pulse(dawn,1.33,1.29,.88,4.87);
        int steps=28;
        Vec3 prev=null;
        for (int i=0;i<=steps;i++) {
            double a=yaw+(i*2./steps-1)*Math.PI*.89;
            Vec3 p=seat.add(5.96*s*Math.cos(a),.028*s,5.96*s*Math.sin(a));
            if (prev!=null) {
                double v=ease(Math.min(i-.5,steps+.5-i)/5.18);
                double air=hold*v;
                var low=prev.add(0,1.9*s,0);
                var high=p.add(0,1.9*s,0);
                m.haze(prev,p,high,low,0x0e0733,(int)(89*air),(int)(178*air));
                m.haze(low,high,p.add(0,7.14*s,0),prev.add(0,7.14*s,0),0x11072a,(int)(178*air),0);
                m.gleam(prev,p,high,low,0x8e51ff,(int)(air*74*(1-flash)),0);
                if (flash>.01) {
                    m.gleam(prev,p,high,low,RED,(int)(air*82*flash),(int)(air*42*flash));
                    m.gleam(low,high,p.add(0,s*5.62,0),prev.add(0,s*5.62,0),0xff231c,(int)(air*42*flash),0);
                }
                if (arc>.01) {
                    // The red front reaches the skyline after the vertical pin.
                    for (int j=0;j<2;j++) {
                        double x=1.69+j*1.46;
                        Vec3 prevBolt=null;
                        for (int k=0;k<=6;k++) {
                            double u=k/6.;
                            double seed=6*(i-1)+k+j*185;
                            double highArc=x+.34*Math.sin(seed*.098+dawn*.23)+.074*Math.sin(seed*4.41)+.19*Math.sin(seed*.42);
                            Vec3 end=prev.lerp(p,u).add(0,s*highArc,0);
                            if (k>0) {
                                int amount=(int)(arc*air*91*(.6+.4*Math.sin(.41*seed)));
                                m.shaft(prevBolt,end,.092*s,.089*s,RED,amount,amount);
                                m.shaft(prevBolt,end,.014*s,.013*s,HOT,amount,amount/2);
                            }
                            prevBolt=end;
                        }
                    }
                }
                // Billowing wisps in the lower sky follow a continuous arc.
                for (int j=0;j<5;j++) for (int k=0;k<4;k++) {
                    boolean right=k==1 || k==2;
                    double x=(i+(right?0:-1))/(double)steps;
                    double y=(j+(k<2?0:1))*.2;
                    double u=.51+.39*Math.cos(TAU*x+.016*dawn+.209*y);
                    double w=.48+.419*Math.sin(TAU*x+.016*dawn+.734*y);
                    double intensity=air*Math.sin(y*Math.PI);
                    double height=5.56*y+.27*Math.sin(37*x+.08*dawn)-.16;
                    m.skyVertex((right?p:prev).add(0,height*s,0),u,(3840.5+255*w)/4096.,
                            0xc1a1ff,intensity*.86);
                }
            }
            prev=p;
        }
    }
}
