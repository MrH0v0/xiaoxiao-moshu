package dev.cleavetime.client;

import dev.cleavetime.rhongo.LanceMove;
import java.util.function.ToDoubleFunction;
import net.minecraft.world.phys.Vec3;

/** The two cameras share pivots and passage times. Sideways angles follow the server, even for a left hand. */
final class RhongoFlourish {
    static final int A=LanceMove.EXTRA.tick(0), B=LanceMove.EXTRA.tick(1), C=LanceMove.EXTRA.tick(2),
            D=LanceMove.EXTRA.tick(3), E=LanceMove.EXTRA.tick(4);
    private record Key(double t, double yaw, double elevation, double side, double force, double shoulder, double plane,
                       double x, double y, double depth, double tip, double rise, double roll) {}
    private static double line(int beat) { return -Math.toRadians(LanceMove.EXTRA.yaw(beat)); }
    private static double sight(int beat) { return Math.tan(line(beat)); }
    // The shoulder changes lead before the point does. Four distinct passes, then a
    // visible compression and a long axial drive. All five crossings use the server angles.
    private static final Key[] KEYS={
        // time     yaw      elevation  side  force  shoulder plane   wrist x/y/depth       sight u/v     roll
        new Key(0,        .16, .48,  0,    0,    .16,   0,       1.022,-.677,.818, .146,.594,  0),
        new Key(A-2.45,   .66, .86,-.26, -.49,   .28,  .58,       .95,-.215,.753, .78,.643,   .91),
        new Key(A-1.27,   .14, .64, .19,  .18,  -.44,  .57,       .66,-.093,.983, .16,.624,   .38),
        new Key(A,     line(0),  0, .53,  .82,  -.88, -.11,       .05,-.234,1.203,sight(0),0,-1.15),
        new Key(A+1.46, -1.12,-.37, .67,  .54,  -.97, -.42,      -.13,-.474,1.073,-1.11,-.42,-1.54),
        new Key(A+2.78,  -.95,-.48, .53, -.18,  -.58, -.57,       .14,-.544,.814,-.81,-.55,-1.32),
        // Low reaping return. The fist stays low until the last third of the lift.
        new Key(B-1.76,  -.31,-.43,-.13,  .12,   .34, -.55,       .34,-.601,.911,-.26,-.43,-.62),
        new Key(B,     line(1),   0,-.53, .66,   .77, -.04,       .77,-.346,1.18,sight(1),0, .71),
        new Key(B+1.37,  .93,  .69,-.54,  .50,   .68,  .72,       .83,-.087,1.15,1.024,.58, 1.32),
        // A short check on the outside. The shaft turns and the third thrust drives through a small gate.
        new Key(C-1.95,  .27,  .25,-.26, -.61,   .33,  .14,       .94,-.418,.629,.22,.17,  .76),
        new Key(C-.92,  -.22,  .05,-.03, -.23,  -.31,  .04,       .75,-.438,.704,-.28,.045,.05),
        new Key(C,     line(2),  0, .20, 1.02,  -.63, -.08,       .28,-.315,1.419,sight(2),0,-.56),
        new Key(C+.61,  -.39, -.03, .29,  .95,  -.67, -.09,       .21,-.29,1.405,-.409,-.016,-.58),
        // Carry over the high shoulder and drive the edge down. Do not recoil back to guard.
        new Key(D-3.27, -.68,  .59, .39, -.29,  -.48,  .58,       .24,-.128,.861,-.51,.457,-1.22),
        new Key(D-1.97, -.38, 1.02, .15, -.49,   .09,  .96,       .33, .025,.739,-.20,.664,-.91),
        new Key(D-.97,   .06,  .61,-.19,  .02,   .36,  .63,       .47, .038,.913,.124,.538,-.10),
        new Key(D,     line(3),  0,-.38,  .88,   .52, -.11,       .66,-.241,1.31,sight(3),0, .71),
        new Key(D+1.48,  .50, -.51,-.49,  .74,   .67, -.60,       .81,-.594,1.176,.486,-.538,1.21),
        new Key(D+2.85,  .57, -.43,-.44,  .45,   .81, -.51,       .90,-.627,.991,.491,-.463,1.43),
        // Set the point on the centre line, hold the rear chamber, then drive past the support.
        new Key(E-4.65,  .51, -.13,-.27, -.56,   .99, -.23,      1.03,-.537,.738,.193,-.142,1.62),
        new Key(E-2.67,  .29,  .11,-.08, -.97,   .84,  .06,      1.05,-.351,.609,.109,.058, 1.14),
        new Key(E-1.69,  .14,  .08, .03, -.87,   .37,  .04,      1.01,-.39,.635,.082,.041, .86),
        new Key(E,           0,  0,   0, 1.16,  -.74,    0,       .39,-.30,1.625, 0,  0,  -.82),
        new Key(E+1.45,      0,  0,   0, 1.12,  -.75,    0,       .39,-.30,1.625, 0,  0,  -.82),
        new Key(E+5.50,   .04,-.08,   0,  .23,  -.17,    0,       .85,-.536,.917,.13,.02, .24),
        new Key(E+11.0,   .16, .48,   0,    0,   .16,    0,      1.022,-.677,.818,.146,.594,0)
    };

    private final Key prev,a,b,next;
    private final double u, span;
    RhongoFlourish(double age) {
        int i=0;
        while(i<KEYS.length-2 && age>KEYS[i+1].t) i++;
        prev=KEYS[Math.max(0,i-1)];
        a=KEYS[i];
        b=KEYS[i+1];
        next=KEYS[Math.min(KEYS.length-1,i+2)];
        span=b.t-a.t;
        u=Math.clamp((age-a.t)/span,0,1);
    }

    // Continuous tangents across contact, with no overshoot at a turn or a held point.
    private static double slope(double l,double r) { return l*r<=0?0:2*l*r/(l+r); }
    private double sample(ToDoubleFunction<Key> read) {
        double x=read.applyAsDouble(a), y=read.applyAsDouble(b), v=(y-x)/span;
        double l=prev==a?0:slope((x-read.applyAsDouble(prev))/(a.t-prev.t),v);
        double r=next==b?0:slope(v,(read.applyAsDouble(next)-y)/(next.t-b.t));
        return x+(y-x)*u*u*(3-2*u)+span*u*(1-u)*((1-u)*l-u*r);
    }
    Vec3 direction(Vec3 facing) {
        Vec3 yawed=facing.yRot((float)-yaw());
        Vec3 right=yawed.cross(new Vec3(0,1,0));
        if (right.lengthSqr()<.001) right=new Vec3(1,0,0);
        Vec3 up=right.normalize().cross(yawed);
        double pitch=elevation();
        return yawed.scale(Math.cos(pitch)).add(up.scale(Math.sin(pitch))).normalize();
    }
    double yaw() { return sample(Key::yaw); }
    double elevation() { return sample(Key::elevation); }
    double side() { return sample(Key::side); }
    double force() { return sample(Key::force); }
    double shoulder() { return sample(Key::shoulder); }
    double plane() { return sample(Key::plane); }
    double x() { return sample(Key::x); }
    double y() { return sample(Key::y); }
    double depth() { return sample(Key::depth); }
    double tip() { return sample(Key::tip); }
    double rise() { return sample(Key::rise); }
    double roll() { return sample(Key::roll); }
}