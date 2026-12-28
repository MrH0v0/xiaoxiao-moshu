package dev.cleavetime.client;

import dev.cleavetime.gaebolg.GaeBolgSignal;
import dev.cleavetime.gaebolg.GaeBolgCharge;
import net.minecraft.world.phys.Vec3;

import static dev.cleavetime.client.GaeBolgAir.*;
import static dev.cleavetime.client.GaeBolgStance.ramp;
import static dev.cleavetime.client.SwordLight.alpha;
import static dev.cleavetime.client.SwordLight.seed;
import static dev.cleavetime.gaebolg.GaeBolgSignal.*;

/** The same shaft is visible in flight and during compression, on the incoming side of a ward. */
final class GaeBolgJavelin {
    private GaeBolgJavelin() {}

    // Reserve the end of the first sweep for visible acceleration.
    // Positions and slopes join at release, 50 ms and 100 ms. The second
    // segment never leads the original flight clock. Resumed shots start at
    // the pierced membrane. A server contact always owns the entire endpoint.
    static double distance(Result kind,boolean initial,double ms,double limit) {
        if(kind!=Result.HURL)return limit;
        double u=ms/50.;
        if(!initial)return Math.min(limit,SPEED*Math.max(0,u));
        double d;
        if(u<0)d=SPEED-.375+.29*u;
        else if(u<1)d=SPEED-.375+u*(.29+.085*u);
        else if(u<2)d=SPEED*u-(SPEED-.46)*(u-1)*(2-u)*(2-u);
        else d=SPEED*u;
        return Math.clamp(d,0,limit);
    }

    static GaeBolgSteel.Axis flight(Vec3 tip,Vec3 axis,int hand,boolean first,Result kind,
                                     double distance,double age,double phase,double size) {
        Vec3 side=transverse(axis),up=side.cross(axis);
        boolean initial=kind==Result.HURL && age==phase;
        double ms=age-50*WINDUP;
        // Continue the hand pass from the outside edge of the sight picture.
        // Fade to the true ray within this first sweep, never on a contact.
        double close=first && initial?1-ramp(ms,0,50):0;
        if(close>0)tip=tip.add(side.scale(hand*.17*close)).subtract(up.scale(.14*close));
        // Bring the butt around the throwing shoulder before it straightens.
        // A downward throw needs this clearance until the shaft is past the hips.
        double steep=ramp(Math.abs(axis.y),.28,.92);
        double relax=.31*(1-steep)*ramp(ms,0,58);
        double cant=kind==Result.HURL && !initial?0:(1-ramp(distance,3,7.8))*(1-relax);
        double join=initial?(1-steep)*(1-ramp(ms,0,78)):0;
        double lateral=(.194+.191*steep)*cant+.085*join-.122*close;
        double pitch=.048*cant-.070*join+.105*close;
        Vec3 body=axis.subtract(side.scale(hand*lateral)).subtract(up.scale(pitch)).normalize();
        var blade=body.cross(up).normalize().scale(.475).add(body.cross(up).cross(body).normalize().scale(.88)).normalize();
        // The fingers finish near the front of the wrap. Keep both ends
        // anchored to the point as the reference returns to the wrap centre.
        double slip=-.192*join;
        var wrist=tip.subtract(body.scale(size*(GaeBolgSteel.TIP+slip)));
        return new GaeBolgSteel.Axis(wrist,body,blade,body.cross(blade),size,1,slip);
    }

    static void paint(RitualMesh m,GaeBolgSignal s,Vec3 eye,long age,long phase,boolean low,int hand,boolean first) {
        Vec3 start=s.grip().subtract(eye),reach=s.point().subtract(s.grip());
        double limit=reach.length();
        if(limit<.01 || start.lengthSqr()>108*108)return;
        double drive=GaeBolgCharge.drive(s.power());
        Vec3 axis=reach.scale(1/limit);
        Vec3 side=transverse(axis);
        var up=side.cross(axis);
        var kind=s.result();
        boolean travel=kind==Result.HURL,ward=kind==Result.PARRY || kind==Result.REND;
        double ms=phase-(travel && age==phase?50*WINDUP:0);
        if(ms<0 || travel && ms>limit/SPEED*50+160)return;
        boolean initial=travel && age==phase;
        double distance=distance(kind,initial,ms,limit);
        var tip=start.add(axis.scale(distance));
        double stay=travel || kind==Result.REND?1:kind==Result.PARRY?1-ramp(ms,125,232):1-ramp(ms,43,167);
        // When a wall or a guard is already inside arm's reach, only the exposed
        // steel survives the impact. Keep the actual point, even at the caster's feet.
        double room=travel?distance-.30:distance-1.10-.86*ramp(-axis.y,.32,.97);
        if(stay>.01 && tip.lengthSqr()>.20 && room>.12) {
            double size=.9375*stay;
            if(!travel || start.lengthSqr()<2) size=Math.min(size,room/(GaeBolgSteel.TIP-GaeBolgSteel.BUTT));
            var steel=flight(tip,axis,hand,first && limit>=SPEED,kind,distance,age,phase,size);
            var body=steel.aim();
            GaeBolgSteel.flying(m,steel);
            if(travel)GaeBolgPressure.wake(m,steel.tip(),axis,side,up,distance,drive,ms,hand,low,first);
            else if(kind!=Result.FADE) {
                // The shaft stays dark against the bright contact. The light is pushed into it.
                var root=tip.subtract(body.scale(.04));
                var quillon=tip.subtract(body.scale(size*1.19));
                m.shaft(quillon,root,.026,.29*size,0xff3216,0,alpha(230*stay));
                m.shaft(quillon,root,.011,.06,0xffcf65,0,alpha(232*stay));
            }
        }
        if(kind==Result.PARRY)
            vent(m,tip,axis,side,up,Math.min(1,limit*.24)*(.48+.52*drive),ms,low);
        if(ward && tip.lengthSqr()>.15)
            resist(m,tip,axis,side,up,drive,ms,age,kind==Result.PARRY,low);
    }

    // The last membrane stops the tip. Its displaced gas vents back out,
    // never into the protected side. A BURST uses the separate ground blast.
    static void vent(RitualMesh m,Vec3 tip,Vec3 axis,Vec3 side,Vec3 up,
                     double force,double t,boolean low) {
        if(t<135 || t>874 || force<.025)return;
        double start=ramp(t,149,223);
        double surge=1-Math.pow(1-ramp(t,183,533),2);
        double sweep=ramp(t,299,836);
        double glow=start*(1-ramp(t,261,564));
        double vapor=start*(1-ramp(t,498,867));
        if(vapor<.01)return;
        Vec3 center=tip.subtract(axis.scale(.19+.97*surge*force));
        double eyeFade=ramp(center.length(),.78,2.85);
        double scale=(.49+1.11*surge)*force;
        falloff(m,center,side.scale(scale*1.58),up.scale(scale),0xff3a09,168*glow*eyeFade);
        int count=low?7:16;
        for(int i=0;i<count;i++) {
            double k=seed(75+i),g=seed(919+i);
            double phi=i*2.4+.29*sweep;
            Vec3 outward=side.scale(Math.cos(phi)).add(up.scale(Math.sin(phi)));
            Vec3 cross=axis.cross(outward);
            double edge=(.18+surge*(1.05+.94*k)+sweep*(.92+.49*g))*force;
            double back=(.27+surge*(.56+1.32*g)+sweep*(1.29+.84*k))*force;
            double width=scale*(.43+.36*g);
            Vec3 root=tip.subtract(axis.scale(.27+back)).add(outward.scale(edge));
            double face=ramp(root.length(),.9,2.63);
            if(face<.012)continue;
            // The backward lean is shorter than the pressure gap. Even the
            // outer corners of the rolled sheets lie ahead of the membrane.
            Vec3 lean=outward.scale(width).subtract(axis.scale(back*.59));
            Vec3 lip=cross.scale(width*1.34);
            if(glow>.01) {
                GaeBolgVapor.roll(m,root,lip,lean,true,0xfff9d7,0xff7335,glow*face*246);
                Vec3 crest=tip.add(outward.scale(edge*1.23)).subtract(axis.scale(.29+.57*back));
                Vec3 rim=cross.scale(.71*width);
                GaeBolgVapor.fold(m,center,crest.subtract(rim),crest.add(rim),center,0,1,
                        0xffdc88,0xff5721,204*glow*eyeFade,91*glow*face);
                m.shaft(center,crest,.084*force,.006,0xff972e,alpha(209*glow*eyeFade),0);
            }
            double ash=ramp(t,262+108*g,438+146*k)*vapor;
            if(ash>.01)GaeBolgVapor.roll(m,root,lip,lean,false,0x79273a,0x392033,169*ash*face);
            // Expelled splinters grow dark before the surviving barb returns.
            Vec3 chip=root.subtract(axis.scale(.59*surge+.69*sweep)).add(outward.scale(.55*surge*force));
            if(!low || i%2==0) {
                Vec3 stem=chip.add(axis.scale(.076+.22*force)).subtract(outward.scale(.34*force));
                GaeBolgScar.spine(m,stem,chip,cross,.045*vapor*force,0,vapor*face,true);
            }
        }
    }

    // The event for each membrane has its own phase. The beating wake uses the cast
    // clock so pressure never resets or draws a false explosion behind the last petal.
    private static void resist(RitualMesh m,Vec3 tip,Vec3 axis,Vec3 side,Vec3 up,
                               double drive,double ms,long age,boolean stop,boolean low) {
        double fade=1-ramp(ms,stop?128:58,265);
        if(fade<.01)return;
        double hit=1-ramp(ms,0,83);
        double force=(.55+.45*drive)*fade;
        double scale=(.76+.39*drive)*(stop?1.05:.96)*(.86+.21*hit+.42*ramp(ms,17,154));
        double flash=(.8+.2*Math.cos(age*.081))*force;
        Vec3 center=tip.subtract(axis.scale(.125));
        double release=stop?ramp(ms,31,216):0;
        // A compressed red wedge flares back along the weapon. The shield remains
        // visible through the narrow root even in the least expensive particle mode.
        var root=tip.subtract(axis.scale(.044));
        var heel=tip.subtract(axis.scale(1.29+.69*scale));
        var base=tip.subtract(axis.scale(2.96+release*1.66));
        falloff(m,center,side.scale(2.59*scale),up.scale(2.12*scale),0x8d0418,191*force);
        // Stretch the dark sheath along the wood. A cross-section alone
        // would become a vertical slash when the contact is seen in profile.
        var along=axis.scale(1.47);
        falloff(m,heel,along,up.scale(.54*scale),0x91011e,148*force);
        falloff(m,heel,along,side.scale(.56*scale),0xb40119,121*force);
        for(int sign=-1;sign<=1;sign+=2) {
            var cross=up.scale(sign*scale);
            var corner=side.scale(sign*scale);
            m.haze(root,heel,heel.add(cross.scale(.49)),root.add(cross.scale(.22)),0xa9041e,alpha(211*force),0);
            m.haze(heel,base,base,heel.add(cross.scale(.49)),0x7d0421,alpha(185*force),0);
            m.shaft(center,center.add(cross.scale(2.03)),.38,.002,0xff471a,alpha(208*flash),0);
            m.shaft(center,center.add(corner.scale(2.67)),.098,.004,0xffda6c,alpha(247*flash),0);
            m.shaft(root,heel.add(cross.scale(.19)),.29,.046,0xff2209,alpha(208*flash),0);
        }
        m.spark(center,scale*1.26,0xff600c,alpha(213*force));
        m.spark(center,scale*.49,0xffed8a,alpha(252*fade));
        m.spark(center,scale*.19,0xfffbdc,alpha(255*fade));
        // Broad layers of hot air turn along the membrane before pulling back into
        // separate red jets. Each one has a gold edge, a hot root and a cooler tail.
        int count=low?5:9;
        int steps=low?6:10;
        for(int i=0;i<count;i++) {
            double k=seed(165+i),g=seed(261+i);
            double phi=i*2.4+.24*Math.sin(age*.009+i)+release*.38;
            var wing=side.scale(Math.cos(phi)).add(up.scale(Math.sin(phi)));
            var tangent=axis.cross(wing);
            double length=(1.04+k*1.78)*scale;
            double crest=.71+.27*Math.sin(age*(.017+.013*g)+i);
            double light=force*(.48+.5*crest);
            Vec3 last=center,lip=Vec3.ZERO;
            double previous=0;
            for(int j=1;j<=steps;j++) {
                double q=(double)j/steps;
                double spread=q*(1.28-.64*q*q)*length*(.77+.46*crest);
                double bend=q*q*length*(.86+.57*g);
                var at=tip.add(wing.scale(spread)).subtract(axis.scale(.12+bend))
                        .add(tangent.scale(length*q*(.24*Math.sin(4*q+phi)-q*.38)));
                double edge=Math.sin(Math.PI*q);
                var flare=tangent.scale((.09+.29*edge)*length).add(wing.scale(.14*edge*length));
                double value=light*edge*ramp(at.length(),.38,1.16);
                GaeBolgVapor.fold(m,last.subtract(lip),at.subtract(flare),at.add(flare),last.add(lip),
                        (double)(j-1)/steps,q,0xff6a3d,0xffffa9,previous*231,value*231);
                m.shaft(last,at,.166*(1.12-q),.131*(1-q),q<.44?0xff911a:0xfe2612,
                        alpha(255*light*(1-q*q)),alpha(222*value));
                if(!low && q<.73)m.shaft(last,at,.028,.018,0xfff193,alpha(228*light),alpha(188*value));
                last=at;
                lip=flare;
                previous=value;
            }
        }
        for(int i=0;i<(low?7:28);i++) {
            double a=age*(.0028+.0021*seed(i+733))+seed(i+614);
            double u=a-Math.floor(a),angle=i*2.39;
            var dir=side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            var offset=dir.scale((.55+1.93*seed(i+71))*scale);
            var at=center.add(offset.scale(u)).subtract(axis.scale(.036+1.69*u*u));
            var from=at.subtract(offset.scale(.16)).add(axis.scale(.35*u*u));
            double value=force*4*u*(1-u)*ramp(at.length(),.52,1.32);
            m.shaft(at,from,.081,.006,0xffbe3e,alpha(233*value),0);
            if(!low && i%2==0)m.spark(at,.135,0xffe571,alpha(215*value));
        }
    }
}
