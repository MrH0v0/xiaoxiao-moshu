package dev.cleavetime.client;

import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;

/** The pierced face and hanging counterweights of the eight-leaf time lock. */
final class RitualLockCanopy {
    private static final double SECTOR = Math.PI / 4;
    private static final double TIP = 49;
    private static final int NIGHT = 0x333653, FLANK = 0x935e34, BRASS = 0xc18a4c;
    private static final int GOLD = 0xffcb70, WHITE = 0xffeed3, QUARTZ = 0x97d9df;
    private static final Vec3 UP = new Vec3(0,1,0);

    static void draw(RitualMesh m, RitualFrame s, ParticleStatus detail) {
        double form = RitualFrame.smooth((s.progress()-.035)/.34);
        if (s.cancelled()) form *= 1-RitualFrame.smooth((s.end()-.10)/.73);
        if (form < .01) return;

        int grains = switch (detail) { case ALL -> 11; case DECREASED -> 6; case MINIMAL -> 0; };
        for (int i=0; i<8; i++) {
            double a = i*SECTOR;
            double lock = RitualFrame.smooth((s.elapsedTicks()-(i+1)*20+1)/4);
            // Two interleaved squares. The four vertices on each square belong to alternate leaves.
            Vec3 start = RitualSky.polar(m,TIP,a,19.9);
            Vec3 stop = RitualSky.polar(m,TIP,a+2*SECTOR,19.9);
            Vec3 inward = m.p(0,19.9,0).subtract(start.lerp(stop,.5)).normalize();
            cornice(m,start,stop,inward,form,i);
            petal(m,a,form,lock);

            // Every crossing is exactly on a half-sector of the octagram. Hang the
            // scale from the crossing and leave the radial sightlines between leaves open.
            double bearing = a+SECTOR*.5;
            double radius = TIP*Math.cos(SECTOR)/Math.cos(SECTOR*.5);
            Vec3 hub = RitualSky.polar(m,radius,bearing,19.68);
            Vec3 tangent = m.forward().scale(Math.cos(bearing)).subtract(m.right().scale(Math.sin(bearing)));
            plummet(m,s,hub,tangent,i,lock,form,grains);
        }
    }

    private static void cornice(RitualMesh m,Vec3 from,Vec3 to,Vec3 inward,double form,int index) {
        int alpha=(int)(237*form);
        Vec3 previous=from;
        for (int i=0; i<12; i++) {
            double t=i/12.0, u=(i+1)/12.0;
            // Rise over one joint and pass under the next. The two bands do not z-fight.
            Vec3 next=from.lerp(to,u).add(0,.45*Math.sin(Math.PI*2*u),0);
            double w=.34+.84*Math.abs(2*t-1), v=.34+.84*Math.abs(2*u-1);
            Vec3 a=previous.add(inward.scale(w)), b=next.add(inward.scale(v));
            Vec3 c=previous.subtract(inward.scale(w)), d=next.subtract(inward.scale(v));
            // Enamel underside, cast lip, and a recessed gold wire on the chamfer.
            m.chased(a,b,d,c,NIGHT,alpha);
            m.chased(c,d,d.add(0,.42,0),c.add(0,.42,0),FLANK,alpha);
            m.line(c,d,.16,index%2==0?BRASS:FLANK,alpha);
            if (i%3==1) {
                Vec3 stitch=previous.lerp(next,.5);
                m.line(stitch.subtract(inward.scale(w)),stitch.add(inward.scale(w)),.18,GOLD,alpha);
                m.line(c,c.lerp(d,.54),.21,GOLD,alpha);
            }
            previous=next;
        }
    }

    private static void petal(RitualMesh m,double angle,double form,double lock) {
        int alpha=(int)(232*form);
        Vec3 rim=RitualSky.polar(m,TIP,angle,19.8);
        Vec3 base=RitualSky.polar(m,15,angle,20.8);
        Vec3 inner=RitualSky.polar(m,20.8,angle,19.4);
        for(int side=-1;side<=1;side+=2) {
            // Long pierced petals between the two squares. The points rise off their face.
            Vec3 shoulder=RitualSky.polar(m,32.5,angle+.14*side,21.9);
            Vec3 bevel=RitualSky.polar(m,31,angle+.105*side,20.3);
            Vec3 toe=rim.lerp(shoulder,.13);
            m.chased(base,shoulder,bevel,inner,NIGHT,alpha);
            m.chased(toe,bevel,shoulder,rim,FLANK,alpha);
            m.line(base,shoulder,.24,BRASS,alpha);
            m.line(shoulder,rim,.21,BRASS,alpha);
            m.line(toe,toe.lerp(bevel,.42),.20,lock>.5?GOLD:BRASS,alpha);
        }
        Vec3 boss=RitualSky.polar(m,46,angle,19.4);
        m.glow(boss,rim,.72,GOLD,(int)(106*form*lock));
    }

    private static void plummet(RitualMesh m,RitualFrame s,Vec3 hub,Vec3 tangent,int station,
                                double lock,double form,int grains) {
        double drop = s.released() ? 1.8*Math.sin(Math.PI*Math.min(1,s.end()/.44)) : 0;
        double length=(station%2==0?6.1:4.6)*form;
        Vec3 crown=hub.add(0,-.6,0);
        Vec3 heel=crown.subtract(UP.scale(length+drop));
        Vec3 middle=heel.lerp(crown,.44);
        int alpha=(int)(240*form);
        for (int sign=-1;sign<=1;sign+=2) {
            Vec3 shoulder=middle.add(tangent.scale(sign*(1.85+.32*lock)*form));
            Vec3 inset=middle.add(tangent.scale(sign*1.03*form));
            m.chased(crown,shoulder,inset,crown.lerp(middle,.29),BRASS,alpha);
            m.chased(shoulder,heel,heel.lerp(middle,.26),inset,NIGHT,alpha);
            m.line(crown,shoulder,.23,GOLD,alpha);
            m.line(shoulder,heel,.23,lock>.5?WHITE:BRASS,alpha);
        }
        // A solid lozenge floats inside the hollow weight. At release the sand
        // streams down through the point, retracing the path it climbed while held.
        Vec3 jewel=middle.add(0,.20*Math.sin(station+s.time()*.055),0);
        Vec3 left=jewel.subtract(tangent.scale(.51*form)), right=jewel.add(tangent.scale(.51*form));
        Vec3 top=jewel.add(0,.93*form,0), bottom=jewel.add(0,-.93*form,0);
        m.quad(left,top,jewel,bottom,lock>.5?QUARTZ:BRASS,alpha);
        m.quad(jewel,top,right,bottom,GOLD,alpha);
        m.spark(jewel,.88,WHITE,(int)(125*form*lock));
        Vec3 seal=hub.add(0,.74,0);
        Vec3 rim=tangent.scale(1.42*form);
        Vec3 crest=seal.add(0,.70*form,0), foot=seal.add(0,-.68*form,0);
        m.chased(crest,seal.add(rim),foot,seal.subtract(rim),NIGHT,alpha);
        m.line(crest,seal.add(rim),.14,BRASS,alpha);
        // This is the same numbered lock as the leaf whose counterweight is seated here.
        m.inscribe(Integer.toString(station+1),seal,tangent,UP,.78*form,lock>.5?WHITE:BRASS,alpha);
        double clock=s.cancelled()?s.elapsedTicks():s.time();
        double flow = s.released() ? -s.elapsedTicks()*.019+RitualFrame.smooth(s.end()/.64)*1.33 : -clock*.019;
        if (s.released() && grains>0) {
            double fall = Math.sin(Math.PI*Math.min(s.end()/.58,1));
            Vec3 sandFoot=heel.add(0,-4.5*fall,0);
            m.shaft(heel,sandFoot,.45,.95,GOLD,(int)(181*fall),0);
        }
        for (int i=0; i<grains; i++) {
            double tick=flow+i*.61803399+station*.213;
            double p=tick-Math.floor(tick);
            double envelope=Math.sin(Math.PI*p)*form;
            Vec3 at=heel.add(tangent.scale(.60*Math.sin(i*4.3+p*5)*p)).add(0,-(.35+4.8*p),0);
            double trail=s.released()?1.18:.38;
            m.shaft(at,at.add(0,s.released()?trail:-trail,0),.16,.035,
                    i%3==0?WHITE:GOLD,(int)(238*envelope),0);
        }
    }

    private RitualLockCanopy() {}
}
