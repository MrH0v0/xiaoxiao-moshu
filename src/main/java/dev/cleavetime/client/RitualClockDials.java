package dev.cleavetime.client;

import dev.cleavetime.net.SpellNet;
import net.minecraft.world.phys.Vec3;

/** The marine chronometer is the roof of the ritual. Its gear train also drives the ground clock. */
final class RitualClockDials {
    private static final double TAU = 2 * Math.PI;
    private static final double RADIUS = 72, ROOF = 78.5;
    private static final int NAVY = 0x263a54, LAPIS = 0x415570, INK = 0x282c37;
    private static final int BRONZE = 0x96623b, BRASS = 0xd9a356, GOLD = 0xffda8a;
    private static final int IVORY = 0xffedc7, TEAL = 0x477b82, ICE = 0xa6e9e2;
    private static final int PORCELAIN = 0xfff2cc, AMBER = 0xffb443, MOON = 0xd0f9ff;
    private static final int NIGHT = 0x25385f, DAY = 0x477e87, OXIDE = 0x483c38;

    // The dial is read from below, twelve at world north, east on the reader's left.
    // Radius and vertical relief are in blocks. Moving the camera never rotates the clock.
    private record Face(RitualMesh mesh, int alpha) {
        Vec3 point(double x, double north, double relief) {
            return mesh.world(-x, ROOF - relief, -north);
        }

        Vec3 polar(double x, double n, double radius, double theta, double depth) {
            return point(x + radius * Math.sin(theta), n + radius * Math.cos(theta), depth);
        }

        // Each plate has a bright reading face, a shadowed outer wall and a recessed inner wall.
        void arc(double x, double n, double inner, double outer, double start, double sweep,
                 int steps, double back, double front, int tint, int edge) {
            Vec3 a = polar(x,n,inner,start,front), b = polar(x,n,outer,start,front);
            Vec3 ab = polar(x,n,inner,start,back), bb = polar(x,n,outer,start,back);
            if (sweep < TAU) mesh.quad(a,b,bb,ab,edge,alpha);
            for (int i = 1; i <= steps; i++) {
                double theta = start + sweep * i / steps;
                Vec3 c = polar(x,n,outer,theta,front), d = polar(x,n,inner,theta,front);
                Vec3 cb = polar(x,n,outer,theta,back), db = polar(x,n,inner,theta,back);
                mesh.quad(a,b,c,d,tint,alpha);
                mesh.quad(b,bb,cb,c,edge,alpha);
                if (inner > 0) mesh.quad(a,d,db,ab,edge,alpha);
                mesh.quad(ab,db,cb,bb,edge,alpha);
                a=d; b=c; ab=db; bb=cb;
            }
            if (sweep < TAU) mesh.quad(a,ab,bb,b,edge,alpha);
        }

        void beam(double x, double n, double bearing, double width, double length,
                  double depth, double thick, int color) {
            double sin=Math.sin(bearing), cos=Math.cos(bearing);
            ClockVoxels.box(mesh, point(x,n,depth), new Vec3(-cos*width*.5,0,sin*width*.5),
                    new Vec3(0,thick*.5,0), new Vec3(-sin*length*.5,0,-cos*length*.5), color,alpha);
        }

        void bar(double angle, double distance, double width, double length, double relief, double thick, int color) {
            beam(Math.sin(angle)*distance,Math.cos(angle)*distance,angle,width,length,relief,thick,color);
        }

        void hub(double relief, double size, int color) {
            ClockVoxels.box(mesh, point(0, 0, relief), new Vec3(size,0,0),
                    new Vec3(0,.16,0), new Vec3(0,0,size), color, alpha);
        }
    }

    static void skyClock(RitualMesh mesh, RitualFrame frame) {
        double forming = RitualFrame.smooth((frame.progress() - .13) / .47);
        if (frame.cancelled()) forming *= 1 - RitualFrame.smooth(frame.end() / .71);
        if (forming <= .005) return;
        Face f = new Face(mesh, (int)(255 * forming));

        double t = train(frame);
        // Once the spring is fully wound the escapement settles to half speed.
        // Applying the same map on rewind retraces every position, including the transition.
        double works = t - .5 * Math.max(0,t - SpellNet.CAST_TICKS);
        chapterRing(f);
        bridges(f);
        gearTrain(f,works);
        dayNight(f,angle(works,390,.67));
        mainHands(f,t);
    }

    private static void chapterRing(Face f) {
        f.arc(0,0,68.7,RADIUS,0,TAU,72,0,2.0,BRASS,BRONZE);
        f.arc(0,0,60.7,69.0,0,TAU,72,.3,1.4,NAVY,INK);
        f.arc(0,0,60,61.6,0,TAU,72,.3,2.0,GOLD,BRONZE);
        for (int i=0;i<60;i++) {
            double a=TAU*i/60;
            boolean hour=i%5==0;
            f.bar(a,hour?64.9:67.0,hour?3.15:1.05,hour?7.1:2.9,1.86,.7,hour?GOLD:IVORY);
            if (i%15==0) {
                f.bar(a,59.1,7.4,7.0,2.2,1.6,BRONZE);
                f.bar(a,58.8,5.8,5.6,3.12,.45,TEAL);
                f.bar(a,57.1,2.7,5.8,3.48,.4,i==0?IVORY:ICE);
            }
        }
    }

    private static void bridges(Face f) {
        // Open spans between the movement, the day/night register and the star atlas.
        for (int i=0;i<4;i++) f.bar(TAU*(i+.5)/4,31,3.6,61,.87,1.54,BRONZE);
        f.beam(-33,0,0,3.4,31,1.04,1.5,BRASS);
        f.beam(-22.5,-11.5,Math.PI/2,3.4,25,1.05,1.5,BRASS);
        // Partial plates leave the gear teeth silhouetted against sky on the open side.
        f.arc(0,0,47,60.6,4.14,1.35,13,.48,1.7,LAPIS,INK);
        f.arc(0,0,40,60.6,1.83,.84,10,.48,1.7,NIGHT,INK);
        // Fixed stellar positions engraved into the southeast quadrant.
        double[] bearings={1.94,2.07,2.19,2.31,2.46,2.55};
        double[] radii={50,54,47,51,45,54};
        for (int i=0;i<bearings.length;i++) {
            double x=radii[i]*Math.sin(bearings[i]), n=radii[i]*Math.cos(bearings[i]);
            double size=i==2?5.8:3;
            f.beam(x,n,0,1.5,size,2.05,.55,ICE);
            f.beam(x,n,Math.PI/2,1.15,size*.85,2.13,.53,IVORY);
        }
    }

    private static void gearTrain(Face f,double ticks) {
        // Module 1.5. Centres lie on the meridian, then on the parallel. An even
        // 12-tooth idler presents a gap at north and east when the driver is at zero.
        double turn=TAU*ticks/142;
        gear(f,-33,11,18,turn,BRASS,GOLD);
        gear(f,-33,-11.5,12,Math.PI/12-turn*18/12,BRONZE,AMBER);
        gear(f,-12,-11.5,16,turn*18/16,LAPIS,BRASS);
    }

    private static void gear(Face f,double x,double n,int teeth,double phase,int web,int rim) {
        double pitch=.75*teeth, root=pitch-1.16, tip=pitch+.91, inner=root-2.5;
        double step=TAU/teeth, front=3.55, back=1.92;
        for (int i=0;i<teeth;i++) {
            double a=phase+i*step;
            // Flat tooth land, two sloping flanks and a root wide enough for the mating land.
            Vec3 in=f.polar(x,n,inner,a-.5*step,front);
            Vec3 out=f.polar(x,n,root,a-.5*step,front);
            Vec3 low=f.polar(x,n,root,a-.5*step,back);
            Vec3 lowIn=f.polar(x,n,inner,a-.5*step,back);
            for (int k=0;k<TOOTH_ANGLES.length;k++) {
                double b=a+TOOTH_ANGLES[k]*step;
                double r=k==1||k==2?tip:root;
                Vec3 nextIn=f.polar(x,n,inner,b,front), next=f.polar(x,n,r,b,front);
                Vec3 nextLow=f.polar(x,n,r,b,back), nextLowIn=f.polar(x,n,inner,b,back);
                f.mesh.quad(in,out,next,nextIn,rim,f.alpha);
                f.mesh.quad(out,low,nextLow,next,BRONZE,f.alpha);
                f.mesh.quad(in,nextIn,nextLowIn,lowIn,OXIDE,f.alpha);
                f.mesh.quad(lowIn,nextLowIn,nextLow,low,BRONZE,f.alpha);
                in=nextIn; out=next; low=nextLow; lowIn=nextLowIn;
            }
        }
        for (int i=0;i<3;i++) f.beam(x,n,phase+Math.PI*i/3,2.0,2*inner+.6,2.79,1.2,web);
        f.beam(x,n,phase,4.8,4.8,3.46,1.3,web);
        f.beam(x,n,Math.PI/4,2.55,2.55,4.23,.5,IVORY);
    }
    private static final double[] TOOTH_ANGLES={-.33,-.15,.15,.33,.5};

    private static void dayNight(Face f,double phase) {
        double x=26,n=23;
        f.arc(x,n,15.6,18,0,TAU,36,1.0,3.85,BRASS,BRONZE);
        f.arc(x,n,0,15.7,phase-Math.PI/2,Math.PI,18,1.3,2.56,DAY,INK);
        f.arc(x,n,0,15.7,phase+Math.PI/2,Math.PI,18,1.3,2.56,NIGHT,INK);
        double sx=x+8*Math.sin(phase), sn=n+8*Math.cos(phase);
        for (int i=0;i<8;i++) {
            double a=phase+i*TAU/8;
            f.beam(sx+5.7*Math.sin(a),sn+5.7*Math.cos(a),a,1.45,2.7,2.98,.55,AMBER);
        }
        f.arc(sx,sn,0,4.5,phase,TAU,8,2.59,3.42,AMBER,BRONZE);
        // Pixel crescent, built from contiguous rows. The notch exposes the night enamel.
        double mx=x-8*Math.sin(phase), mn=n-8*Math.cos(phase);
        for (int i=0;i<CRESCENT.length;i++) {
            double offset=(i-3)*1.35, lateral=CRESCENT[i][0], width=CRESCENT[i][1];
            f.beam(mx+lateral*Math.cos(phase)+offset*Math.sin(phase),
                    mn-lateral*Math.sin(phase)+offset*Math.cos(phase),phase,width,1.35,3.15,1.05,MOON);
        }
        f.beam(x,n,Math.PI/4,2.7,2.7,3.25,.9,GOLD);
        f.beam(x,n+16.0,Math.PI/4,3.7,3.7,4.05,.7,IVORY);
    }
    private static final double[][] CRESCENT={{.7,4.1},{-1.05,6.3},{-2.75,4.8},{-3.4,4.2},
            {-2.75,4.8},{-1.05,6.3},{.7,4.1}};

    private static void mainHands(Face f,double t) {
        double hour = angle(t, 770, 2.20), minute = angle(t, 172, 5.67), sweep = angle(t, 54, .20);
        // All three hands clear the register and gear axles. Wide dark shoulders
        // keep the three coloured profiles legible where they pass over the movement.
        f.bar(hour,13.5,6.4,41,4.95,.95,INK);
        f.bar(hour,15.1,4.7,37.8,5.52,.45,BRASS);
        f.bar(hour,27,8.0,10,5.62,.59,GOLD);
        f.bar(hour,34,4.0,8,5.62,.59,GOLD);
        f.bar(hour,17,1.8,25,5.86,.20,IVORY);
        f.bar(minute,20.1,4.5,57,6.43,.75,NAVY);
        f.bar(minute,20.2,2.65,56,6.96,.38,ICE);
        f.bar(minute,42.1,5.4,11,6.98,.56,TEAL);
        f.bar(minute,45.4,2.9,18,7.35,.30,ICE);
        f.bar(sweep,23.8,2.45,79.4,7.95,.60,INK);
        f.bar(sweep,23.8,1.6,79.4,8.41,.34,PORCELAIN);
        f.bar(sweep,-12.6,4.7,7.4,8.44,.46,BRASS);
        f.hub(8.79,5.0,NAVY);
        f.hub(9.15,3.4,BRASS);
        f.hub(9.52,1.85,IVORY);
    }

    static double angle(double ticks, double period, double offset) {
        return offset + TAU * (ticks % period) / period;
    }

    static double train(RitualFrame frame) {
        if (frame.released()) return frame.elapsedTicks() - 400 * RitualFrame.smooth(frame.end() / .89);
        if (frame.cancelled()) {
            double left = 1 - Math.min(1, frame.end() * 2.2);
            return frame.elapsedTicks() + 2.4 * (1 - left * left * left);
        }
        return frame.elapsedTicks();
    }

    private RitualClockDials() {}
}
