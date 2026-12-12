package dev.cleavetime.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.cleavetime.sword.SwordForm;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

/** All inputs are camera-relative world coordinates. Charge, flight and contact have independent clocks. */
final class SwordLight {
    static final Vec3 UP=new Vec3(0,1,0), EAST=new Vec3(1,0,0), SOUTH=new Vec3(0,0,1);
    private static final double TAU=Math.PI*2;
    private SwordLight() {}
    static double ease(double u) { return RitualFrame.smooth(u); }
    static int alpha(double v) { return (int)Math.clamp(v,0,255); }
    static double seed(int i) {
        double v=Math.sin(i*74.713+9.21)*43758.5453;
        return v-Math.floor(v);
    }
    private static Vec3 polar(Vec3 x,Vec3 y,double angle) {
        return x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
    }

    static void held(RitualMesh m,SwordForm form,Vec3 feet,Vec3 guard,Vec3 axis,Vec3 edge,
                     double held,double release,double time,double reach,double visibility,double units) {
        boolean dark=form==SwordForm.MORGAN;
        double charge=Math.clamp(held/form.chargeTicks,0,1);
        double gather=visibility*(release<0?1:1-ease(release/(form.impactTick-1)));
        Vec3 side=edge.cross(axis).normalize();
        if(gather>.005) {
            SwordAtmosphere.add(SwordAtmosphere.GATHER,dark,feet,UP,EAST,6,charge,time,gather,0,1);
            double excess=Math.max(0,held-form.chargeTicks);
            double drive=form.overdrive(held);
            // Integrate a speed ramp. Multiplying the world clock by power teleports every speck.
            double haste=.62*(excess-74*(1-Math.exp(-excess/74)));
            gathering(m,feet,guard,axis,edge,side,charge,time+haste,gather,dark,drive);
            if(drive>.001) ascent(m,guard,axis,edge,side,time+haste,drive,gather,dark);
            if(dark) tendrils(m,feet,guard,axis,side,charge,time,gather,held,release);
            else goldWind(m,feet,guard,axis,edge,side,charge,time,gather);
            double wind=ease((charge-(dark?.28:.16))/.63)*gather;
            if(wind>.005) wrap(m,guard,axis,edge,side,time,wind,dark);
            if(!dark && charge>.28)
                SwordAtmosphere.add(SwordAtmosphere.BLADE,false,guard,axis,side,
                        1.10+.32*charge,charge,time,wind,-1,1);
        }
        SwordPressure.charge(m,feet,form,held,release,visibility);
        if(release >= form.impactTick)return;
        double lift=held-form.chargeTicks+4+Math.max(0,release);
        double power=ease(lift/1.6)*visibility;
        if(power<.005)return;
        double sweep=release<0?0:ease((release-form.impactTick+2.8)/2.8);
        double tip=(SwordRelic.Pose.bladeLengthAt(12)-.20)*units;
        double length=litLength(form,held,release,tip,reach);
        SwordAtmosphere.add(SwordAtmosphere.BLADE,dark,guard,axis,side,length,release,time,power,sweep,Math.sqrt(form.power(held)));
        double width=dark?Math.min(9,.12+length*(.065*(1-sweep)+.019*sweep)):Math.min(11,.12+length*(.061*(1-sweep)+.020*sweep));
        width *= Math.sqrt(form.power(held));
        if(release<0 || release<3)
            updraft(m,guard,axis,edge,side,tip,length,lift,dark,power*(1-ease(release/3)));
        if(!SwordAtmosphere.available())column(m,guard,axis,edge,side,length,width,time,power,dark);
        else {
            // A narrow inner filament holds the bright energy to the blade even along a grazing sight line.
            Vec3 end=guard.add(axis.scale(length));
            if(dark)for(int sign:new int[]{-1,1}) {
                Vec3 seam=end.add(edge.scale(sign*width*.88*ease((length-tip)/6)));
                m.shaft(guard,seam,.035,Math.min(.95,.12*width),0xffe0f6,alpha(236*power),alpha(213*power));
            } else m.shaft(guard,end,.045,Math.min(1.8,width*.38),0xfff5b3,alpha(246*power),alpha(216*power));
        }
        if(release>form.impactTick-.62 && release<form.impactTick+.52) {
            double flash=1-Math.abs(release-form.impactTick)/.62;
            Vec3 contact=guard.add(axis.scale(Math.min(length,2.2)));
            Vec3 transverse=edge.cross(axis).normalize();
            double cut=power*flash;
            m.shaft(contact.subtract(axis.scale(.75)),contact.add(axis.scale(1.05)),
                    .06,.018,dark?0xffdfed:0xfff8cc,alpha(228*cut),alpha(140*cut));
            for(int sign:new int[]{-1,1}) {
                Vec3 shard=contact.add(transverse.scale(sign*(dark?1.30:.65))).add(axis.scale(-.46));
                m.shaft(contact,shard,dark?.11:.055,.012,dark?0xff6d9a:0xffdf78,alpha(196*cut),0);
            }
            ring(m,feet.add(0,.18,0),EAST,SOUTH,2.3+flash*4.2,dark?.7:.18,
                    dark?0xf53354:0xe6af4e,(dark?190:78)*flash,.22);
        }
    }

    private record Grain(double radius,double angle,double height,double bend,double offset,
                         double speed,double size,boolean hot) {}
    private static final Grain[] GRAINS=makeField();
    private static Grain[] makeField() {
        int streams=23, laps=36;
        Grain[] field=new Grain[streams*laps];
        for(int i=0;i<field.length;i++) {
            int stream=i%streams, lap=i/streams;
            double jitter=seed(i+17), angle=stream*2.399963+(jitter-.5)*.68;
            double r=19+46*seed(stream+51)+13*jitter;
            double banks=seed(i+54);
            field[i]=new Grain(r,angle,.24+18*banks*banks,.60+1.29*seed(stream+36),
                    (lap+.91*jitter)/laps,.010+.005*seed(i+63),.34+.66*seed(i+64),i%13==0);
        }
        return field;
    }
    // The last part of every orbit is in the blade's own frame. An arriving speck banks around
    // the shoulders before it climbs the steel; only the distant approach is centred on the feet.
    private static Vec3 grain(Grain g,Vec3 feet,Vec3 guard,Vec3 axis,Vec3 edge,Vec3 side,double phase,double drive) {
        double approach=ease(phase/.60);
        double spiral=ease((phase-.60)/.31);
        double climb=ease((phase-.85)/.15);
        double angle=g.angle+g.bend*(.66*approach+2.9*spiral);
        double bank=1.46+1.6*g.size+g.bend;
        double radius=((1-approach)*g.radius*(1+.46*drive)+approach*bank)*(1-spiral);
        double height=g.height*(1-.80*approach)+.14+.13*Math.sin(2*angle+6*phase);
        if(spiral==0)return feet.add(radius*Math.cos(angle),height,radius*Math.sin(angle));
        Vec3 centre=feet.add(0,height,0).lerp(guard,spiral);
        Vec3 swirl=centre.add(radius*Math.cos(angle),.35*Math.sin(Math.PI*spiral),radius*Math.sin(angle));
        Vec3 wind=polar(edge,side,angle+7.4*climb).scale(.27*spiral*(1-.93*climb));
        return swirl.add(wind).add(axis.scale(spiral*(.06+1.25*climb)));
    }

    private static void gathering(RitualMesh m,Vec3 feet,Vec3 guard,Vec3 axis,Vec3 edge,Vec3 side,
                                  double charge,double time,double visibility,boolean dark,double drive) {
        // Near particles are sub-pixel glints with an occasional bright ember. Cap angular size
        // so a speck crossing the eye never turns into a screen-sized diamond.
        int count=GRAINS.length+(int)(414*drive);
        var view=new FrustumIntersection(new Matrix4f(RenderSystem.getProjectionMatrix())
                .mul(RenderSystem.getModelViewMatrix()).mul(m.transform()));
        for(int i=0;i<count;i+=dark?2:1) {
            Grain g=GRAINS[i%GRAINS.length];
            boolean extra=i>=GRAINS.length;
            double u=(time*g.speed+g.offset+(extra?.467:0))%1;
            Vec3 p=grain(g,feet,guard,axis,edge,side,u,drive);
            boolean trail=g.hot || i%5==0;
            Vec3 prior=trail?grain(g,feet,guard,axis,edge,side,
                    Math.max(0,u-g.speed*(g.hot?1.16:.51)*(1+.70*drive)),drive):p;
            // The biggest halo is .18 * 1.34 * 3.3 < .80 blocks. Keep a margin
            // for the camera bias and include the full streak, even at the view edge.
            if(!view.testSphere((float)p.x,(float)p.y,(float)p.z,1f+(float)p.distanceTo(prior)))continue;
            double d=p.length();
            if(d<.23)continue;
            double near=ease((u-.44)/.40), arrival=1-ease((u-.965)/.035);
            double power=ease(u/.084)*arrival*(.48+.52*charge)*visibility*ease((d-.23)/.20);
            if(extra)power*=ease((count-i)/43.);
            double sparkle=.47+.53*ease(.5+.5*Math.sin(24.8*u+g.angle*1.2+g.size*10.));
            double size=Math.min(d*(g.hot?.011:.006),g.size*(.18-.129*near)*(1+.34*drive))*(.82+.18*sparkle);
            int amber=dark?(i%7==0?0xff384b:0xff983a):0xffb326;
            int white=dark?(i%7==0?0xffa993:0xffe6ac):0xfffbc1;
            if(trail){
                m.shaft(prior,p,.002,size*.87,amber,0,alpha(199*power));
                m.spark(p,size*(g.hot?3.3:2.2),amber,alpha(101*power*sparkle));
            }
            m.spark(p,size*(dark?1.86:1.48),amber,alpha(233*power*sparkle));
            m.spark(p,size*.79,white,alpha(255*power));
        }
    }

    // Broken tongues of light follow the slower grains around the shoulders. Their crests
    // turn from a horizontal current into vertical filaments without a second emitter.
    private static void goldWind(RitualMesh m,Vec3 feet,Vec3 guard,Vec3 axis,Vec3 edge,Vec3 side,
                                 double charge,double time,double visibility) {
        double wind=ease((charge-.09)/.67)*visibility;
        if(wind<=.01)return;
        for(int i=0;i<12;i++){
            Grain g=GRAINS[23*i+7*i%23];
            double loop=(time*(.021+.007*g.size)+seed(i+17))%1;
            double head=.575+.46*loop;
            double length=.072+.083*g.size;
            double power=wind*ease(loop/.20)*(1-ease((loop-.85)/.15));
            Vec3 last=null;
            double oldWidth=0;
            for(int j=0;j<=14;j++){
                double u=j/14., phase=Math.min(.996,head-length*(1-u));
                Vec3 next=grain(g,feet,guard,axis,edge,side,phase,0);
                double width=(.029+.062*g.size)*Math.pow(Math.sin(u*Math.PI),1.65)
                        *(.44+.56*Math.sin(3.2*u)) *ease((next.length()-.32)/.48);
                if(last!=null) {
                    m.shaft(last,next,oldWidth*4,width*4,0xffa62d,alpha(91*power),alpha(91*power));
                    m.shaft(last,next,oldWidth,width,i%3==0?0xffffde:0xffd657,alpha(216*power),alpha(226*power));
                }
                last=next;oldWidth=width;
            }
        }
    }
    // Let the leading light clear the tip before accelerating. The projected arc is also
    // the cap for early releases, so the painted wake never extends past the real edge.
    // Irregular bursts of torn silk peel off the shoulders and climb the sword.
    // Keep the guard readable and let the broad ends break into sparks higher up.
    private static void ascent(RitualMesh m,Vec3 root,Vec3 axis,Vec3 edge,Vec3 side,
                               double time,double drive,double gain,boolean dark) {
        for(int k=0;k<24;k++){
            double phase=(time*(.016+.018*seed(k+41))+seed(k+82))%1.;
            double energy=gain*ease(drive*2.6-k/15.)*ease(phase/.13)*(1-ease((phase-.76)/.24));
            if(energy<.004)continue;
            Vec3 prev=null,outer=null;
            for(int j=0;j<=11;j++){
                double t=j/11., q=Math.max(0,phase-.25*(1-t)), h=.45+q*q*(12+23*drive);
                double a=k*2.39996+(dark?-1:1)*(q*(3.1+4.3*seed(k+5))+.16*Math.sin(12*q+k));
                Vec3 radial=polar(edge,side,a);
                double r=(.44+.108*h+.52*(1-ease(q/.27)))*(1+.78*drive)*(.76+.47*seed(k+44));
                Vec3 p=root.add(axis.scale(h)).add(radial.scale(r));
                Vec3 o=p.add(radial.scale((dark?.49:.27)*drive*Math.sin(Math.PI*t)*(.60+h*.054)));
                double light=energy*ease((p.length()-.66)/.95);
                if(j>0 && light>.004){
                    m.veil(prev,p,o,outer,dark?0x170519:0xffce3a,alpha((dark?224:142)*light));
                    m.shaft(outer,o,.012+.012*drive,.009,dark?0xfc3156:0xfffece,
                            alpha(220*light*t),alpha(244*light*t));
                }
                if(j==11)m.spark(p,.072+.046*drive,dark?0xff587e:0xfff4ab,alpha(244*light));
                prev=p;outer=o;
            }
        }
    }

    static double litLength(SwordForm form,double held,double release,double tip,double reach) {
        double cut=Math.max(0,release);
        double t=Math.clamp(held-form.chargeTicks+4+cut+.81*cut*cut,0,24);
        double advance=t*(.19+t*(.021+.0017*t*t));
        return Math.min(edgeLength(form,held,reach,release),tip+advance);
    }

    private static void updraft(RitualMesh m,Vec3 guard,Vec3 axis,Vec3 edge,Vec3 side,
                                double tip,double length,double age,boolean dark,double power) {
        double front=power*(1-ease((length-35)/54));
        if(front>.01) {
            Vec3 head=guard.add(axis.scale(length));
            double radius=.18+length*.12;
            m.spark(head,radius,dark?0xff4074:0xffbc39,alpha(242*front));
            m.shaft(head.subtract(axis.scale(radius*1.7)),head.add(axis.scale(radius*1.6)),
                    radius*.56,.012,dark?0xffe6ff:0xffffde,alpha(238*front),alpha(142*front));
        }
        // Short secondary flares keep the upwards flow readable beside a close camera.
        for(int k=0;k<16;k++){
            double t=age-seed(k+50)*9.;
            if(t<=0)continue;
            double u=t%(13+5*seed(k+61));
            double h=.09*u+.083*u*u;
            double glow=power*ease(u/1.5)*(1-ease((u-9)/4))*ease((length-tip-h)/.36);
            if(glow<.01)continue;
            Vec3 normal=polar(edge,side,k*2.39996+age*.054);
            Vec3 root=guard.add(axis.scale(tip+h)).add(normal.scale(.11+.33*h));
            Vec3 tail=root.subtract(axis.scale(.17+.23*h)).subtract(normal.scale(.035*h));
            m.shaft(tail,root,.009,.027+.009*h,dark?0xff9cb8:0xffe296,0,alpha(224*glow));
            m.spark(root,.046+.014*h,dark?0xffe4f0:0xffffde,alpha(218*glow));
        }
    }

    static double edgeLength(SwordForm form,double held,double reach,double release) {
        double initial=form==SwordForm.MORGAN?142:176;
        double height=initial+(form.range(form.fullChargeTicks())-initial)*form.overdrive(held);
        if(release<0)return height;
        // The tip sweeps out an arc until it meets the plane through the locked endpoint.
        // Its projection along the path increases to reach, including the contact pose.
        double angle=SwordMotion.sample(form,form.chargeTicks,release).angle();
        double projected=Math.max(.0001,Math.cos(Math.toRadians(angle)));
        return Math.min(height,Math.max(0,reach)/projected);
    }
    private static void wrap(RitualMesh m,Vec3 guard,Vec3 axis,Vec3 edge,Vec3 side,double time,double power,boolean dark) {
        for(int k=0;k<3;k++) {
            Vec3 previous=guard;
            for(int j=0;j<=14;j++) {
                double u=j/14., a=k*TAU/3+u*8.1-time*(dark?.28:.18);
                Vec3 p=guard.add(axis.scale(u*1.30)).add(polar(edge,side,a).scale((.025+.11*Math.sin(Math.PI*u))*power));
                if(j>0) m.shaft(previous,p,.041,.024,dark?(k==0?0xfff2ff:0xf51c83):0xffee96,alpha(201*power),alpha(244*power));
                previous=p;
            }
        }
    }
    // Alternating tight hooks and broad streaming shadows. Only a few moving lips
    // catch violet light, so the negative shapes stay legible around the hands.
    private static void tendrils(RitualMesh m,Vec3 feet,Vec3 guard,Vec3 axis,Vec3 side,double charge,double time,
                                 double vis,double held,double release) {
        Vec3 end=guard.add(axis.scale(1.19));
        double intensity=(.27+.73*ease(charge/.72))*vis;
        // Each late pulse pulls the ink partway back. On release the inner
        // hooks are drawn into the moving blade first, the torn ends follow.
        double cycle=(held-SwordForm.MORGAN.chargeTicks)*TAU/SwordForm.MORGAN.pulsePeriod();
        double squeeze=ease((charge-.65)/.35)*(.14+.24*Math.pow(.5+.5*Math.cos(cycle),2));
        Vec3 heart=end.lerp(guard,ease(release/3.6)*.65);
        m.spark(heart,.33+.44*charge,0xf01c56,alpha(245*intensity));
        m.spark(heart,.12+.17*charge,0xffefff,alpha(254*intensity));
        for(int k=0;k<24;k++) {
            Vec3 old=null,oldLip=null;
            boolean longCurl=k%3==0;
            double radius=(longCurl?4.2:1.55)+(longCurl?3.7:2.4)*seed(k+9);
            double twist=(1.4+seed(k+35)*2.3)*(k%5==0?-1:1);
            double lag=time*(.026+.035*seed(k+12));
            double origin=.22+2.95*seed(k+13);
            double delay=.68*seed(k+23);
            for(int j=0;j<=32;j++) {
                double u=j/32.,remain=1-u;
                double draw=squeeze+(1-squeeze)*ease((release-delay-1.18*remain)/2.8);
                double beat=10*u-3.6*lag+k;
                double angle=k*2.39996+twist*u+lag+.27*Math.sin(beat)+draw*(.75+1.7*u);
                Vec3 radial=polar(EAST,SOUTH,angle);
                double hook=Math.sin(Math.PI*u);
                double y=(feet.y-end.y+origin)*remain+hook*(.76*Math.sin(6*u+k)+.33*Math.sin(beat));
                double reach=radius*remain*(1.+.16*Math.sin(beat-.9))*(1.-.97*draw);
                Vec3 p=heart.add(radial.scale(reach+.36*hook*draw))
                        .add(0,y*(1.-draw),0).add(side.scale(.21*hook*Math.sin(k+2.*lag)))
                        .add(axis.scale(draw*remain*(longCurl?3.8:1.65)));
                double wave=.5+.5*Math.sin(beat+.56*Math.sin(2.6*angle));
                double width=(longCurl?.44:.25)*hook*(.09+.91*wave*wave+.48*draw)*Math.min(1,p.length()*.53);
                Vec3 lip=p.add(radial.scale(width*(.38+.71*Math.cos(beat))))
                          .add(0,width*(.81+.35*Math.cos(angle)),0);
                if(old!=null) {
                    double near=ease((p.length()-.48)/.60)*intensity;
                    m.veil(old,oldLip,lip,p,0x08020c,alpha(255*near));
                    double lit=(k%5==0?.78:.12+.35*draw)*ease((wave-.47)/.46)*near;
                    int dye=k%5==0?0x9434cb:0xd40833;
                    m.shaft(oldLip,lip,width*.89,width*.68,dye,alpha(175*lit),alpha(219*lit));
                    if(k%5==0)m.shaft(oldLip,lip,width*.15,width*.12,0xffb3ee,alpha(236*lit),alpha(245*lit));
                }
                old=p;oldLip=lip;
            }
        }
    }

    // A dense blade of coloured light, its white seams and wider translucent tongues share one root.
    private static void column(RitualMesh m,Vec3 root,Vec3 axis,Vec3 edge,Vec3 side,double length,
                               double width,double time,double power,boolean dark) {
        Vec3[] prev=new Vec3[12];
        for(int j=0;j<=11;j++) {
            double u=j/11.;
            Vec3 c=root.add(axis.scale(length*u));
            double r=.032+width*Math.pow(u,.84)*(.93+.07*Math.sin(u*14-time*.19));
            Vec3[] section=new Vec3[12];
            for(int k=0;k<12;k++){
                double a=k*TAU/12;
                double ripple=1+.13*Math.sin(a*3-u*18+time*.22);
                section[k]=c.add(polar(edge,side,a).scale(r*ripple));
            }
            if(j>0)for(int k=0;k<12;k++){
                int n=(k+1)%12;
                int tint=dark?(k%4==0?0xa60836:k%3==0?0x430c53:0x180c22):(k%3==0?0xffde72:0xffaf28);
                m.veil(prev[k],prev[n],section[n],section[k],tint,alpha((dark?225:123)*power));
                if(k%3==0)m.shaft(prev[k],section[k],.06+r*.30,.06+r*.49,dark?0xfa1746:0xffce48,alpha(177*power),alpha(184*power));
            }
            prev=section;
        }
        for (int k=0;k<(dark?7:11);k++) {
            double offset=k*2.39996;
            Vec3 previous=root,oldLip=root;
            for (int j=1;j<=13;j++) {
                double u=j/13., turn=offset+u*(dark?1.3:1.9)+.19*Math.sin(u*11-time*.18+k);
                double scale=width*Math.pow(u,.83);
                Vec3 radial=polar(edge,side,turn);
                Vec3 p=root.add(axis.scale(length*u)).add(radial.scale(scale*(.86+.21*Math.sin(u*17-time*.24+k))));
                Vec3 lip=p.add(radial.scale(scale*.45*(.6+.4*Math.sin(u*20+k-time*.19)))).add(axis.scale(scale*.16));
                m.haze(previous,p,lip,oldLip,dark?0xdb1945:0xffc94d,alpha((dark?135:152)*power),0);
                if (k%3==0) m.shaft(previous,p,.08+scale*.18,.06+scale*.24,dark?0xff3e78:0xfff4b0,alpha(170*power),alpha(211*power));
                previous=p; oldLip=lip;
            }
        }
        Vec3 end=root.add(axis.scale(length));
        if(dark) {
            for(int sign:new int[]{-1,1}) {
                Vec3 seam=end.add(edge.scale(sign*width*.46));
                m.shaft(root,seam,.06,width*.78,0xff1640,alpha(222*power),alpha(239*power));
                m.shaft(root,seam,.022,width*.36,0xffeef9,alpha(252*power),alpha(252*power));
            }
        } else {
            m.shaft(root,end,.08,width*4.3,0xffab23,alpha(140*power),alpha(186*power));
            m.shaft(root,end,.06,width*2.2,0xffea75,alpha(240*power),alpha(255*power));
            m.shaft(root,end,.039,width*1.14,0xffffed,alpha(252*power),alpha(255*power));
        }
    }

    static void ring(RitualMesh m,Vec3 centre,Vec3 x,Vec3 y,double r,double width,int color,double opacity,double phase) {
        if(r<=.015 || opacity<1)return;
        Vec3 last=centre.add(x.scale(r));
        for(int i=1;i<=44;i++) {
            double a=TAU*i/44;
            double scallop=1+.026*Math.sin(3*a+phase)+.019*Math.sin(7*a-phase*2);
            Vec3 p=centre.add(polar(x,y,a).scale(r*scallop));
            if(i==44)p=centre.add(x.scale(r));
            m.glow(last,p,width*(1+.20*Math.sin(a*3+phase)),color,alpha(opacity));
            last=p;
        }
    }
    static void bolt(RitualMesh m,Vec3 from,Vec3 to,Vec3 x,Vec3 y,double jitter,int color,double power,int key) {
        Vec3 previous=from;
        for(int i=1;i<=8;i++) {
            double u=i/8.;
            Vec3 p=from.lerp(to,u).add(x.scale((seed(17*i+key)-.5)*jitter*Math.sin(u*Math.PI)))
                    .add(y.scale((seed(31*i+key)-.5)*jitter*Math.sin(u*Math.PI)));
            m.glow(previous,p,.17,color,alpha(198*power));
            m.glow(previous,p,.046,0xffe8ff,alpha(240*power));
            if(i==4) m.glow(p,p.add(x.scale(jitter*.6)).add(y.scale(jitter*.8)),.073,color,alpha(180*power));
            previous=p;
        }
    }
    static void debris(RitualMesh m,Vec3 c,double r,int color,int opacity) {
        Vec3 x=EAST.scale(r), y=UP.scale(r*.83), z=SOUTH.scale(r*.92);
        Vec3 a=c.subtract(x).subtract(z), b=c.add(x).subtract(z), d=c.subtract(x).add(z), e=c.add(x).add(z);
        m.veil(a.add(y),b.add(y),e.add(y),d.add(y),color,opacity);
        for(Vec3[] edge:new Vec3[][]{{a,b},{b,e},{e,d},{d,a}})
            m.veil(edge[0].add(y),edge[1].add(y),edge[1].subtract(y),edge[0].subtract(y),color,opacity);
    }

    static void distant(RitualMesh m,Vec3 emitter,double rAge) {
        double seconds=rAge*SwordForm.ENERGY_STRETCH/20.;
        double distance=emitter.length();
        double visibility=ease((distance-30)/29)*(1-ease((distance-260)/90));
        if(visibility<.003 || seconds<-.20 || seconds>1.54)return;
        if(SwordAtmosphere.flare(emitter,seconds,visibility))return;
        Vec3 normal=emitter.normalize(), x=normal.cross(UP);
        x=x.lengthSqr()<.00001?EAST:x.normalize();
        Vec3 y=x.cross(normal).normalize();
        double pre=ease((seconds+.20)/.118)*(1-ease((seconds+.01)/.048));
        double flash=ease((seconds-.003)/.026)*(1-ease((seconds-.085)/.034));
        double needles=ease((seconds-.112)/.035)*(1-ease((seconds-.245)/.082));
        double haze=ease((seconds-.20)/.19)*(1-ease((seconds-.83)/.71));
        m.spark(emitter,8+6*haze,0xd81871,alpha((64*pre+65*flash+112*haze)*visibility));
        if(pre>.01)m.spark(emitter,.48,0xffd4f1,alpha(236*pre*visibility));
        if(haze>.01) {
            for(int k=0;k<12;k++) {
                double a=k*2.40+.28*seconds;
                m.spark(emitter.add(polar(x,y,a).scale(1.1+2.8*seed(k))),2.1+seed(k+7),
                        k%3==0?0xb548dc:0xda1e77,alpha(124*haze*visibility));
            }
        }
        boolean flying=needles>.001;
        double energy=(flying?needles:flash)*visibility;
        if(energy<.002)return;
        double gap=flying?4.1+8.3*ease((seconds-.114)/.211):0;
        for(int k=0;k<4;k++) {
            double a=(flying?.252:.82)+k*Math.PI*.5;
            Vec3 dir=polar(x,y,a), cross=polar(x,y,a+Math.PI*.5);
            Vec3 root=emitter.add(dir.scale(gap));
            double len=flying?(k%2==0?48:31):(k%2==0?22:18);
            double width=flying?.56:2.1;
            Vec3 belly=root.add(dir.scale(flying?len*.35:width*.74)),tip=root.add(dir.scale(len));
            m.veil(root,belly.add(cross.scale(width)),tip,belly.subtract(cross.scale(width)),0xffeff4,alpha(252*energy));
            m.veil(root,belly.add(cross.scale(width*.54)),tip.subtract(dir.scale(len*.075)),
                    belly.subtract(cross.scale(width*.54)),0x210b24,alpha(248*energy));
        }
        if(flying)ring(m,emitter,x,y,2.9,.10,0xffe5ed,226*energy,0);
        m.spark(emitter,.30,0xffffff,alpha(250*energy));
    }

    static void airborne(RitualMesh mesh,Vec3 point,Vec3 axis,Vec3 side,Vec3 up,double local,boolean dark,int seed) {
        if(local<0 || local>27)return;
        double t=local/27, opacity=1-ease(t);
        Vec3 outward=polar(side,up,seed*2.39996+.75*t);
        Vec3 outer=point.add(outward.scale(.15+Math.sqrt(t)*(dark?4.1:3.1)));
        Vec3 ember=point.add(axis.scale(.65+2.5*t)).add(outward.scale(.26+2.3*Math.sqrt(t)));
        mesh.shaft(ember,outer,.30*(1-t),.035,dark?0xf53574:0xffc851,alpha(192*opacity),alpha(100*opacity));
        mesh.spark(outer,.13+.19*opacity,dark?0xfda4ea:0xffe99b,alpha(203*opacity));
    }

    static void channel(RitualMesh m,Vec3 a,Vec3 b,Vec3 side,double length,double ageA,double ageB,
                        boolean dark,int segment,double distance,double distanceEnd,boolean water,double dropA,double dropB,
                        double clearance) {
        double span=a.distanceTo(b);
        if(ageB<0 || ageA>44 || span<.001)return;
        Vec3 along=b.subtract(a).normalize();
        double threshold=Math.min(8,length*.40);
        double gain=ease((distance-1.8)/threshold);
        double heat=gain*(1-ease((ageB-12)/31));
        if(heat<.002)return;
        // A continuous current moves downstream even after the two banks have separated.
        // Its phase is continuous across segments and uses fractional time, not 8-bit age.
        double scale=Math.sqrt(side.length());
        double frequency=.25/scale;
        // The roots span the full channel. Flaring the tips by the same
        // factor a second time folds neighbouring quads across a near camera.
        double loaded=ease((side.length()-3)/9);
        double flare=1-loaded*(1-1/scale);
        // Use a common horizontal tangent. Adjacent pieces must meet even at a sharp drop.
        Vec3 forward=UP.cross(side).normalize();
        boolean stream=SwordWake.stream(m.transform(),a.add(0,.14,0),b.add(0,.14,0),side,
                distance*frequency-ageA*.17,distanceEnd*frequency-ageB*.17,dark,alpha(234*heat));
        if(!stream)m.shaft(a.add(0,.065,0),b.add(0,.065,0),dark?.76:.46,dark?.86:.49,
                dark?0xbc173c:0xfda43f,alpha(168*heat),alpha(157*heat));
        for(int sign:new int[]{-1,1}) {
            Vec3 lastRoot=null,lastFold=null,lastLip=null;
            Vec3 firstRoot=null,firstCrown=null;
            int firstOpacity=0;
            for(int j=0;j<=3;j++) {
                double u=j/3., d=distance+(distanceEnd-distance)*u, age=ageA+(ageB-ageA)*u;
                double birth=.11+.08*Math.sin(d*.27+sign), lift=ease((age-birth)/1.28);
                double leading=ease(age/.65)*(1-ease((age-2.9)/4.4));
                double drift=ease((age-birth)/15);
                double phase=d*.48+age*.39+sign*2.9+.79*Math.sin(d*.33+sign*4.1);
                double packet=Math.max(0,.53+.43*Math.sin(d*.37-age*.16+sign*1.6)
                                           +.28*Math.sin(d*.74+age*.27-sign*.8));
                double crest=Math.pow(Math.max(0,.55+.45*Math.sin(phase)),1.8)*packet;
                double height=(dark?.32:.19)+(dark?5.1:2.85)*crest;
                double sheet=lift*heat;
                double convergence=.18+.82*ease((length-d)/(3+side.length()));
                double bank=.36+drift*(.45+.19*Math.sin(phase)+.12*Math.sin(d*.29-age*.24+sign*.9));
                Vec3 root=a.lerp(b,u).add(side.scale(sign*bank*convergence)).add(0,.09,0);
                if((j==0 || j==3) && ageB<26.5) {
                    // The foot settles onto the exposed floor. Early jets clear the old bank;
                    // their supply recedes from the hilt first, leaving the current below.
                    double full=ease((d-1.8)/threshold);
                    double spent=ease((age-5.5-6*d/length)/15.);
                    double pulse=lift*(1-.85*spent);
                    double depth=Math.clamp(j==0?dropA:dropB,0,(dark?7.:5.8)*scale);
                    double throat=ease((d-2.)/Math.min(14*scale,.54*length));
                    double swell=(dark?5.55:5.1)*(.83+.29*packet+.15*leading)*(.34+.66*scale)*(1-.34*loaded);
                    // Keep the floor current and far bank. Lower only the
                    // foreground tongues as the remote core starts to swell.
                    double near=clearance*(1-ease((d/length-.36)/.62));
                    double rise=pulse*(depth*(1.12+(.40-.26*loaded)*throat)+throat*swell)*(1-.67*near);
                    Vec3 crown=root.add(0,rise,0)
                            .add(forward.scale(-throat*pulse*(1.+1.03*packet+.50*leading)*scale*(1-.53*loaded)))
                            .add(side.scale(sign*pulse*(.68+.62*packet)*convergence*flare));
                    int opacity=alpha(255*full*ease(age/.74)*(1-spent*spent)*(1-.64*near));
                    if(j==0) { firstRoot=root;firstCrown=crown;firstOpacity=opacity; }
                    else {
                        SwordWake.sheet(m.transform(),firstRoot,root,crown,firstCrown,
                                distance*frequency+sign*1.7,distanceEnd*frequency+sign*1.7,
                                dark,ageA,ageB,firstOpacity,opacity);
                        // Overlapping pools of backlight, weighted by spacing so charging
                        // a wider wake doesn't wash out the silhouette of the destination.
                        m.spark(root.lerp(crown,.54),4.7*scale,dark?0xff1748:0xffaf26,
                                alpha(opacity*.16*pulse*(distanceEnd-distance)/scale));
                        if(throat>.01 && age>.74)
                            bankEmbers(m,root.add(0,depth,0),forward,side.scale(sign*convergence),
                                    age,scale,throat*swell*(1-.67*near),full*throat,segment*47+sign*181,dark);
                    }
                }
                Vec3 fold=root.add(along.scale(-lift*(.38+.74*crest)))
                        .add(side.scale(sign*lift*(.34+.69*crest))).add(0,lift*height*.62,0);
                Vec3 lip=fold.add(along.scale(-lift*(.47+1.72*crest)))
                        .add(side.scale(sign*lift*(.12+.98*crest))).add(0,lift*height*.38,0);
                if(lastRoot!=null) {
                    int face=dark?0x441433:(water?0xd09442:0xf7a130);
                    m.haze(lastRoot,root,fold,lastFold,face,alpha(187*sheet),alpha(103*sheet));
                    m.haze(lastFold,fold,lip,lastLip,dark?0x8e1d64:0xffcd59,alpha(173*sheet),alpha(27*sheet));
                    double shine=sheet*ease((packet-.26)/.74);
                    m.shaft(lastFold,fold,.10+.33*crest,.16+.28*crest,dark?0xea3669:0xffe98d,alpha(149*shine),alpha(219*shine));
                    m.shaft(lastLip,lip,.06+.12*crest,.06+.10*crest,dark?0xc991ff:0xfffaad,alpha(155*shine),alpha(174*shine));
                }
                lastRoot=root;lastFold=fold;lastLip=lip;
            }
            if(segment%3==Math.floorMod(sign,3)) {
                int k=segment*11+sign;
                double born=2+7*seed(k), t=(ageB-born)/(dark?17.:13.);
                if(t<=0 || t>=1)continue;
                double flight=4*t*(1-t);
                Vec3 p=a.lerp(b,seed(k+7)).add(side.scale(sign*(.52+t*(1.7+2.8*seed(k+3)))))
                        .add(along.scale(-t*(.8+1.6*seed(k+1)))).add(0,.15+flight*(1.4+(dark?3.6:2.)*seed(k+5)),0);
                double fade=heat*ease(t/.13)*(1-ease((t-.63)/.37));
                if(dark)debris(m,p,.17+.19*seed(k+2),0x4b3749,alpha(232*fade));
                else m.shaft(p.add(along.scale(.48)).add(0,.38*(2*t-1),0),p,.04,.18,
                        water?0xffffff:0xffe6a1,alpha(55*fade),alpha(231*fade));
            }
        }
    }
    private static void bankEmbers(RitualMesh m,Vec3 rim,Vec3 forward,Vec3 out,double age,
                                   double scale,double height,double heat,int salt,boolean dark) {
        for(int i=0;i<4;i++) {
            int k=salt+i*13;
            double flight=(age-.74-9*seed(k))/(9.+7*seed(k+1));
            if(flight<=0 || flight>=1)continue;
            double liftOff=1-(1-flight)*(1-flight);
            Vec3 ember=rim.add(0,height*(.25+liftOff*(.64+.66*seed(k+2))),0)
                    .add(forward.scale(-scale*(seed(k+3)+2.2*liftOff)))
                    .add(out.scale(.31+1.65*flight*seed(k+4)));
            double glint=heat*ease(flight/.15)*(1-ease((flight-.49)/.51));
            double size=(.09+.15*seed(k+6))*Math.sqrt(scale);
            m.spark(ember,size*2.8,dark?0xff2947:0xff9b16,alpha(80*glint));
            m.spark(ember,size,dark?0xffb583:0xfffbcb,alpha(255*glint));
        }
    }
}
