package dev.cleavetime.client;

import dev.cleavetime.sword.SwordForm;
import net.minecraft.world.phys.Vec3;
import static dev.cleavetime.client.SwordLight.*;

/** Ejecta stay attached to the contact point. Each height and each particle has its own birth time. */
final class SwordAftermath {
    private static final double TURN=2*Math.PI;
    private SwordAftermath() {}
    private static double ramp(double from,double to,double age){return ease((age-from)/(to-from));}
    private static Vec3 radial(double a){return new Vec3(Math.cos(a),0,Math.sin(a));}

    // Radius of the outer stream increases monotonically with altitude, including after control is lost.
    static double flare(double height,double freedom){
        double h=Math.max(0,height), lip=ramp(.20,1,h/57.);
        return 2.55+.019*h+(.68+2.45*freedom)*Math.pow(lip,1.35);
    }
    // On short casts the field packs the charge into a smaller volume. Base it on
    // the shot, never the moving camera. All witnesses thus see the same rupture.
    private static double confinement(double scale,double reach) {
        double span=Math.max(1.1,reach/30.);
        return scale<=span?1:(span+.12*(scale-span))/scale;
    }
    static void draw(RitualMesh m,Vec3 ground,double age,boolean dark,double scale,double floorDrop,double reach){
        if(age<0 || age>=53)return;
        double below=floorDrop/scale;
        Vec3 bed=ground.add(0,-below,0);
        double focus=dark?confinement(scale,reach):1.;
        SwordAtmosphere.add(SwordAtmosphere.LANDING,dark,ground,UP,EAST,112,age,focus,1,below,scale);
        if(scale>1)m.place(ground,ground,0,0,1,0,scale,scale);
        if(dark)breach(m,ground,age,scale,below,focus);else spill(m,ground,age,below);
        SwordPressure.landing(m,ground,age,dark,scale);
        ejecta(m,ground,age,dark);
        cooling(m,bed,age,dark);
        if(scale>1)m.placeInWorld();
    }
    private static void spill(RitualMesh m,Vec3 ground,double t,double below) {
        double born=ramp(0,3.9,t), exposure=1-ramp(17,29,t);
        double high=Math.min(104,7.6*t+.23*t*t);
        if(!SwordAtmosphere.available() && exposure>.001){
            Vec3 top=ground.add(0,high,0);
            m.shaft(ground.add(0,-below-.4,0),top,1+born*7,2+born*6,0xffb62d,alpha(230*born*exposure),alpha(213*born*exposure));
            m.shaft(ground.add(0,-below-.4,0),top,born*3.6,born*2.8,0xffffd7,alpha(250*born*exposure),alpha(232*born*exposure));
        }
        // Several uneven folds catch light at the foot before the faster fingers leave it.
        double rootFlash=ramp(.04,1.6,t)*(1-ramp(3.4,14.,t));
        for(int i=0;i<9 && rootFlash>.002;i++) {
            double angle=i*2.39996, rise=ramp(.08+.63*seed(i),2.4+i*.09,t);
            Vec3 out=radial(angle);
            Vec3 root=ground.add(out.scale(.18+.38*seed(i+16))).add(0,-below-.28,0);
            Vec3 shoulder=root.add(out.scale(.63+.84*rise)).add(0,rise*(1.5+2.8*seed(i+35)),0);
            Vec3 crown=shoulder.add(out.scale(.19+.48*rise)).add(0,rise*(2.+3.5*seed(i+8)),0);
            double power=rootFlash*rise;
            m.shaft(root,shoulder,.55,.30,0xffd361,alpha(230*power),alpha(209*power));
            m.shaft(shoulder,crown,.31,.025,0xfff8c7,alpha(232*power),0);
        }
        // Successive ribbons leave the ground and travel to open ends. Their tails unpin first.
        for(int k=0;k<18;k++){
            double launch=.42+seed(k+13)*6.8, angle=k*2.399963;
            double bottom=Math.max(0,(t-19-seed(k+29)*13)*(2.4+1.6*seed(k+31)));
            double top=Math.min(high,Math.max(0,t-launch)*(4.7+2.4*seed(k+3)));
            top=Math.min(top,40+49*seed(k+7));
            if(top<=bottom+.45)continue;
            Vec3 last=null,lip=null;
            double prevWidth=0,prevAlpha=0;
            for(int j=0;j<=13;j++){
                double u=j/13., h=bottom+(top-bottom)*u-(below+.4)*(1-u),local=t-Math.max(0,h)*.094;
                double free=ramp(7,26,local),spread=flare(h,free)*(.69+.39*seed(k+24));
                double travelling=h-(5.1+.72*seed(k))*t;
                double twist=angle+.12*Math.sin(travelling*.098+k)+.0018*h+free*.29;
                spread*=.93+.07*Math.sin(travelling*.18+angle*2.);
                Vec3 normal=radial(twist), tangent=radial(twist+Math.PI/2);
                Vec3 centre=ground.add(normal.scale(spread)).add(0,h,0);
                double envelope=Math.sin(Math.PI*u);
                double fold=.48+.52*ramp(-.58,.71,Math.sin(travelling*.19+1.8*angle));
                double w=(.19+free*.33+h*.007)*(.09+.91*envelope)*fold;
                Vec3 rim=centre.add(tangent.scale(w*1.85)).add(normal.scale(w*.34));
                double a=ramp(launch,launch+2.6,t)*(1-ramp(27+seed(k)*4,47+seed(k+1)*4,local))*
                        (bottom>.1 ? ramp(0,.18,u):1)*(1-ramp(.82,1,u));
                if(last!=null){
                    m.haze(last,centre,rim,lip,k%3==0?0xffe99e:0xffa434,alpha(112*a),0);
                    m.shaft(last,centre,prevWidth,w,k%3==0?0xfff7b7:0xffc04b,alpha(182*prevAlpha),alpha(183*a));
                }
                last=centre;lip=rim;prevWidth=w;prevAlpha=a;
            }
        }
    }

    private static void breach(RitualMesh m,Vec3 ground,double t,double scale,double below,double focus){
        if(t<6.4)burningSpray(m,ground,t,focus);
        double fill=ramp(0,3.4,t), press=ramp(1.1,10.2,t), tear=ramp(11.22,14.2,t);
        double radius=(3.3+10.3*press)*fill*focus;
        Vec3 core=ground.add(0,(.70+4.25*press)*fill*focus,0);
        SwordAtmosphere.impact(ground.lerp(core,scale),(t-SwordForm.MORGAN_BURST)*SwordForm.ENERGY_STRETCH,true,true);
        if(t<12.6 && fill>.01){
            double raw=fill*(1-ramp(11,12.15,t));
            if(!SwordAtmosphere.available()) {
                double rise=ramp(10.55,11.74,t);
                double heart=(1+5.05*press)*fill*focus*(1-.35*ramp(10.85,12.28,t));
                if(below>0)m.shaft(ground.add(0,-below-.4,0),core,heart*.38,heart*.56,0xffb645,alpha(180*raw),alpha(240*raw));
                m.spark(core,heart*2.15,0xffab30,alpha(248*raw));
                m.spark(core,heart,0xffffcf,alpha(253*raw));
                if(rise>0)m.shaft(core,core.add(0,25*rise,0),.63*heart,.10,0xffe7e7,alpha(248*raw),0);
            }
            for(int k=0;k<7;k++){
                double a=TURN*k/7+.15*Math.sin(.41*t+k);
                Vec3 foot=ground.add(radial(a).scale(radius*.96)).add(0,.3,0);
                Vec3 cap=ground.add(radial(a+.66).scale(radius*.65)).add(0,radius*1.17,0);
                double jitter=(1.1+2.3*press)*focus;
                bolt(m,foot,cap,radial(a+1.2),UP,jitter,0xda91ff,raw*(.35+.65*seed((int)(t/1.5)+k)),37*k+(int)(t/1.5));
            }
            // At ground level jets of raw light escape under the edge of the storm.
            for(int k=0;k<24;k++){
                double a=2.39996*k+.04*t;
                double heat=raw*(.50+.48*Math.sin(t*1.27+k));
                Vec3 start=ground.add(radial(a).scale(.72*radius)).add(0,.26,0);
                Vec3 shoulder=ground.add(radial(a+.12).scale(radius*(1.14+.23*seed(k)))).add(0,focus*heat*3.3,0);
                Vec3 hook=ground.add(radial(a+.32).scale(radius*(1.22+.42*seed(k)))).add(0,focus*heat*(4.0+4.*seed(k+22)),0);
                m.shaft(start,shoulder,.59*focus,.98*focus,0xffad28,alpha(188*heat),alpha(243*heat));
                m.shaft(shoulder,hook,.87*focus,.014,0xffeb89,alpha(240*heat),alpha(46*heat));
            }
        }
        // The pressure fronts outlive the dark field and climb the rising jet.
        for(int k=0;k<3;k++){
            double age=Math.max(0,t-(11.25+.40*k));
            double life=fill*(1-ramp(20+k,34+2*k,t));
            if(life<.001)continue;
            double r=radius*(1.10+.10*k)+age*(.51+.08*k)+13.6*(1-focus)*ramp(0.,5.,age);
            double h=radius*(.21+.39*k)+age*(.28+.99*k);
            for(int l=0;l<3;l++) {
                double a=l*TURN/3+k*.38+t*(.034+k*.005);
                double span=TURN/3*(1.03-.47*ramp(2.,19.,age)*seed(l+4*k));
                arc(m,ground.add(0,h,0),r,(.32+.40*press)*(1.-.42*tear),
                        a,span,.26+tear*.36,k==0?0xf4cbdb:0xd2dafa,life*.89,t*.12+k);
            }
        }
        if(t<=11.22)return;
        double h=Math.min(113,(t-11.22)/.046);
        for(int k=0;k<9;k++){
            double start=Math.max(0,(t-24-seed(k+14)*9)*3.4), lastA=0;
            if(start>=h)continue;
            Vec3 last=null;
            for(int j=0;j<=13;j++){
                double u=j/13., y=start+(h-start)*u-(below+.4)*(1-u), resident=t-Math.max(0,y)*.046;
                double a=k*2.39996+y*.037+.13*Math.sin(t*.23+y*.11+k);
                double w=(1+3.2*tear)*(1+.40*y/90.);
                Vec3 p=ground.add(radial(a).scale(w*(.73+.15*Math.sin(y*.28+t*.31+k)))).add(0,y,0);
                double f=ramp(11.22,12.14,resident)*(1-ramp(25,44,resident))*(1-ramp(.88,1,u))*
                        (start>0?ramp(0,.14,u):1);
                if(last!=null){
                    m.shaft(last,p,(k%3==0?.76:.34)*w,(k%3==0?.87:.39)*w,0xf3214b,alpha(168*lastA),alpha(173*f));
                    m.shaft(last,p,.20*w,.27*w,k%3==0?0xfff4ff:0xec88eb,alpha(245*lastA),alpha(236*f));
                }
                last=p;lastA=f;
            }
        }
    }
    private static void cooling(RitualMesh m,Vec3 foot,double t,boolean dark) {
        if(t<10 || t>=53)return;
        for(int k=0;k<34;k++){
            double birth=10+17*seed(k+116), life=18+9*seed(k+41), u=(t-birth)/life;
            if(u<=0 || u>=1)continue;
            double f=ramp(0,.12,u)*(1-ramp(.29,1,u))*(1-ramp(48,53,t));
            double a=k*2.39996,r=(dark?3.1:1.6)+(dark?8.0:3.8)*seed(k+6);
            Vec3 p=foot.add(radial(a).scale(r)).add(0,.14+u*(.24+1.44*seed(k+3)),0);
            Vec3 q=p.add(radial(a+.33).scale(.16+.97*seed(k+25))).add(0,.06,0);
            m.shaft(p,q,.14+.11*(1-u),.025,dark?0xe04c61:0xffb443,alpha(173*f),alpha(18*f));
        }
    }
    private static void arc(RitualMesh m,Vec3 o,double r,double width,double from,double span,double wobble,
                            int color,double opacity,double phase){
        Vec3 last=null;
        int steps=Math.max(6,(int)Math.ceil(38*span/TURN));
        for(int j=0;j<=steps;j++){
            double u=j/(double)steps,a=from+span*u;
            Vec3 p=o.add(radial(a).scale(r+wobble*Math.sin(3*a+phase))).add(0,wobble*Math.sin(2*a-phase),0);
            double edge=span>TURN*.995?1:.20+.80*Math.sin(u*Math.PI);
            if(last!=null)m.shaft(last,p,width*(.6+edge),width*(.6+edge),color,alpha(203*opacity*edge),alpha(228*opacity*edge));
            last=p;
        }
    }
    // Fast shreds leave the hot front before the heavy clods. Length falls
    // with speed as they separate into embers around the newly visible field.
    private static void burningSpray(RitualMesh m,Vec3 ground,double t,double focus) {
        for(int i=0;i<58;i++) {
            double age=t-1.6*seed(i+322),life=2.35+2.45*seed(i+197);
            if(age<=0 || age>=life)continue;
            double u=age/life, pitch=.19+1.25*seed(i+39);
            Vec3 dir=radial(i*2.39996).scale(Math.cos(pitch)).add(0,Math.sin(pitch),0);
            double speed=Math.exp(-.91*age);
            double r=(8+9*seed(i+77))*(1-speed);
            Vec3 end=ground.add(dir.scale(focus*r)).add(0,-focus*3.6*u*u,0);
            Vec3 back=end.subtract(dir.scale(focus*Math.min(r,4.3*speed+.21))).add(0,focus*.37*u,0);
            double width=focus*(.034+.070*seed(i+237))*(1-.60*u);
            int light=alpha(247*ramp(0,.18,u)*(1-ramp(.59,1,u)));
            m.shaft(back,end,width*.18,width,0xff862d,0,light);
            m.shaft(back.lerp(end,.38),end,width*.26,width*.47,0xfff1ac,0,light);
        }
    }

    private static void ejecta(RitualMesh m,Vec3 ground,double t,boolean dark){
        // Erupted clods return to the bank; luminous grains tear off the outer flares and keep rising.
        for(int i=0;i<(dark?54:36);i++){
            double birth=seed(i+51)*(dark?12:9), age=t-birth, life=14+10*seed(i+73);
            if(age<=0 || age>=life)continue;
            double u=age/life,a=i*2.39996;
            Vec3 p=ground.add(radial(a).scale(.6+u*(dark?25:10)*(.38+.62*seed(i+6))))
                    .add(0,.17+u*(1-u)*(dark?40:28)*(.44+.56*seed(i+37)),0);
            debris(m,p,(dark?.23:.13)+seed(i+81)*(dark?.41:.24),dark?0x58404e:0x9a7146,
                    alpha(246*ramp(0,.08,u)*(1-ramp(.76,1,u))));
        }
        for(int i=0;i<(dark?148:174);i++){
            double birth=seed(i+80)*32,age=t-birth,life=8+13*seed(i+43);
            if(age<=0 || age>=life)continue;
            double u=age/life,a=i*2.39996,free=ramp(7,28,birth);
            double base=seed(i+12)*(.9+(dark?14:3.5)*free),height=1+seed(i+16)*(2+20*free);
            Vec3 v=radial(a+.25*Math.sin(u*3+i)).scale((.20+.71*seed(i+93))*(.89+free)*(dark?1:.43));
            Vec3 p=ground.add(radial(a).scale(base)).add(v.scale(age)).add(0,height+age*(.42+.79*seed(i+46))+.9*Math.sin(3*u+i),0);
            double f=ramp(0,.13,u)*(1-ramp(.54,1,u))*(1-ramp(49,53,t));
            double size=.08+.28*seed(i+71);
            m.shaft(p.subtract(v.scale(.94)).add(0,-.65,0),p,.04,size,dark?0xf65c9b:0xfdb34e,0,alpha(211*f));
            m.spark(p,size*1.75,dark?(i%5==0?0xffca77:0xdf88e8):(i%4==0?0xffffb6:0xffc44a),alpha(230*f));
        }
    }
}
