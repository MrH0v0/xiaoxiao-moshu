package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

/** The two bells, their gold mounts and the moving sand share one fixed pivot. */
final class RitualHourglass {
    private static final int BRONZE = 0x855024, AMBER = 0xd68c36, GOLD = 0xffcf70, IVORY = 0xfff2bf;
    private static final int ENAMEL = 0x342b40, CHAMPAGNE = 0xffdea1;
    private static final int SIDES = 12;
    private static final double STEP = Math.PI * 2 / SIDES;
    private static final double[] HEIGHT = {0, 1.9, 4.0, 8.6, 14.0, 17.6, 19.8, 21.3, 22.8};
    private static final double[] RADIUS = {1.05, 1.27, 2.45, 6.3, 10.6, 12.45, 13.1, 13.0, 12.1};
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private record Mount(RitualMesh m, Vec3 pivot, Vec3 axis, Vec3 across, Vec3 depth,
                         double scale, double light) {
        Vec3 at(double h, double radius, double azimuth) {
            return pivot.add(axis.scale(h * scale))
                    .add(across.scale(radius * scale * Math.cos(azimuth)))
                    .add(depth.scale(radius * scale * Math.sin(azimuth)));
        }

        int alpha(double value) { return (int)Math.round(value * light); }

        void rail(Vec3 a, Vec3 b, double width, int color, int alpha) {
            m.line(a, b, width * scale, color, alpha(alpha));
        }

        void halo(Vec3 a, Vec3 b, double width, int color, int alpha) {
            m.glow(a, b, width * scale, color, alpha(alpha));
        }
    }

    static void draw(RitualMesh m, RitualFrame s) {
        double p = s.progress();
        double invert = RitualFrame.smooth((p - .48) / .36);
        // The two cups strike the waist together on the first confirmed frame. This
        // is a short axial compression; the half turn belongs exclusively to charging.
        double stamp = s.released() ? 1-RitualFrame.smooth((s.end()-.11)/.50) : 0;
        double tilt = Math.toRadians(58 - 23*stamp) + Math.PI * invert;
        double c = Math.cos(tilt), n = Math.sin(tilt);
        double growth = RitualFrame.smooth(p / .43);
        double power = .22 + .78 * RitualFrame.smooth(p / .41);
        if (s.cancelled()) power *= 1 - .96 * RitualFrame.smooth(s.end() / .66);
        Mount g = new Mount(m, m.p(0,RitualFrame.GLASS_HEIGHT,0), UP.scale(c).add(m.right().scale(n)).scale(1-.63*stamp),
                m.right().scale(c).subtract(UP.scale(n)), m.forward(),
                .25 + .75 * growth, power);
        double transfer = .35 + .47 * RitualFrame.smooth((p - .49) / .47);
        if (s.released()) transfer += .16 * RitualFrame.smooth(s.end() / .32);
        double clock = s.cancelled() ? s.elapsedTicks() : s.time();
        pile(g, -1, transfer, clock);
        pile(g, 1, 1 - transfer, clock);
        stream(g, s, transfer);
        for (int side = -1; side <= 1; side += 2) {
            bell(g, side);
            crown(g, side);
        }
        for (int i = 0; i < SIDES; i++) {
            Vec3 a = g.at(0, 1.4, i * STEP), b = g.at(0, 1.4, (i+1) * STEP);
            g.rail(a,b,.57,IVORY,255);
            g.halo(a,b,1.22,GOLD,75);
        }
        m.spark(g.pivot(), 1.55*g.scale(), IVORY, g.alpha(145));
        if (s.released()) outflow(g, s.end());
    }

    private static void bell(Mount g, int side) {
        for (int i = 0; i < SIDES; i++) {
            double a = (i + .25) * STEP, b = a + STEP;
            for (int j = 0; j + 1 < HEIGHT.length; j++) {
                Vec3 lo = g.at(side*HEIGHT[j], RADIUS[j], a);
                Vec3 hi = g.at(side*HEIGHT[j+1], RADIUS[j+1], a);
                Vec3 other = g.at(side*HEIGHT[j], RADIUS[j], b);
                Vec3 far = g.at(side*HEIGHT[j+1], RADIUS[j+1], b);
                // Fresnel highlights follow the actual camera across the twelve planar cuts.
                Vec3 normal = other.subtract(lo).cross(hi.subtract(lo)).normalize();
                double rim = 1 - Math.abs(normal.dot(lo.normalize()));
                double gleam = rim * rim;
                int tint = i%3 == 0 ? 0x7989ba : 0x6297b0;
                g.m.veil(lo,other,far,hi,tint,g.alpha(19 + 79*gleam));
                if (gleam > .52)
                    g.rail(lo,hi,.13,0xc4d9e9,(int)(120*gleam));
                // Reflections widen over the belly and taper at the throat.
                if (i%3 == 1 && j > 0 && j < HEIGHT.length-2) {
                    double h0 = HEIGHT[j]/22.8, h1 = HEIGHT[j+1]/22.8;
                    double l0 = .18 + .24*h0, l1 = .18 + .24*h1;
                    double w0 = .26*Math.sin(Math.PI*h0), w1 = .26*Math.sin(Math.PI*h1);
                    g.m.veil(lo.lerp(other,l0),lo.lerp(other,l0+w0),hi.lerp(far,l1+w1),
                            hi.lerp(far,l1),0xd9dfef,g.alpha(54 + 49*gleam));
                }
            }
            if (i%3 == 0) {
                Vec3 foot = g.at(side*16.9,12.45,a);
                Vec3 elbow = g.at(side*20.6,13.35,a);
                Vec3 lip = g.at(side*23,13.1,a);
                g.rail(foot,elbow,.20,CHAMPAGNE,212);
                g.rail(elbow,lip,.43,GOLD,233);
            }
        }
    }

    private static void crown(Mount g, int side) {
        for (int i = 0; i < SIDES; i++) {
            double a = (i + .25)*STEP, b = a+STEP, middle = (a+b)*.5;
            Vec3 lip = g.at(side*22.7,13.2,a), lipB = g.at(side*22.7,13.2,b);
            Vec3 ledge = g.at(side*23.8,14.2,a), ledgeB = g.at(side*23.8,14.2,b);
            g.m.quad(lip,lipB,ledgeB,ledge,BRONZE,g.alpha(244));
            g.rail(lip,lipB,.24,CHAMPAGNE,235);
            g.rail(ledge,ledgeB,.32,GOLD,242);
            Vec3 rim = g.at(side*25.25,13.25,a), rimB = g.at(side*25.25,13.25,b);
            g.m.quad(ledge,ledgeB,rimB,rim,ENAMEL,g.alpha(252));
            g.rail(rim,rimB,.30,CHAMPAGNE,248);
            Vec3 rimMid = g.at(side*24.6,13.56,middle);
            g.rail(ledge.lerp(ledgeB,.25),rimMid,.17,AMBER,236);
            g.rail(rimMid,ledge.lerp(ledgeB,.75),.17,CHAMPAGNE,236);
            // The clock's hinge sits on the folded return of the collar.
            Vec3 inner = g.at(side*25.45,11.15,a), innerB = g.at(side*25.45,11.15,b);
            g.m.quad(rim,rimB,innerB,inner,BRONZE,g.alpha(249));
            g.rail(inner,innerB,.19,GOLD,230);
            if (i%4==0) {
                Vec3 peak = g.at(side*28,12.8,middle);
                Vec3 bead = g.at(side*26.25,13.03,middle);
                Vec3 left = rim.lerp(rimB,.29), right = rim.lerp(rimB,.71);
                g.m.quad(left,right,bead,bead,AMBER,g.alpha(248));
                g.m.quad(left,bead,peak,peak,ENAMEL,g.alpha(250));
                g.m.quad(bead,right,peak,peak,BRONZE,g.alpha(250));
                g.rail(left,peak,.22,CHAMPAGNE,240);
                g.rail(peak,right,.18,GOLD,238);
            }
        }
    }

    // Tessellate the two surfaces on a square grid bent into a disc. Adjacent patches
    // share UVs across the entire mound, including the summit seen from directly below.
    private static void pile(Mount g, int side, double fill, double clock) {
        int cells = 8;
        double radius = 11.0*Math.cbrt(fill);
        double tiles = radius*.20;
        for (int face=0; face<2; face++) {
            Vec3[][] grid = new Vec3[cells+1][cells+1];
            for (int x=0; x<=cells; x++) {
                for (int z=0; z<=cells; z++) {
                    double u = 2.0*x/cells-1, v = 2.0*z/cells-1;
                    double dx = u*Math.sqrt(1-v*v*.5), dz = v*Math.sqrt(1-u*u*.5);
                    grid[x][z] = dune(g,side,fill,radius,Math.hypot(dx,dz),Math.atan2(dz,dx),face==1);
                }
            }
            for (int x=0; x<cells; x++) {
                for (int z=0; z<cells; z++) {
                    g.m.sand(grid[x][z],grid[x+1][z],grid[x+1][z+1],grid[x][z+1],
                            x*tiles/cells,z*tiles/cells,(x+1)*tiles/cells,(z+1)*tiles/cells,
                            face==0 ? 0xffe2b0 : 0xc69c72,g.alpha(251));
                }
            }
        }
        // Isolated grains along the foot soften the silhouette from the crown end, too.
        for (int i=0; i<64; i++) {
            double a = i*2.39996;
            double t = .99 + .035*Math.sin(i*13.73);
            Vec3 grain = dune(g,side,fill,radius,t,a,true);
            Vec3 edge = grain.add(g.across.scale((.13+.09*(i%3))*g.scale));
            g.rail(grain,edge,.14 + .04*(i%4),i%4==0 ? CHAMPAGNE : AMBER,213);
        }
        for (int i=0; i<23; i++) {
            double t = clock*.012+i*.61803;
            t -= Math.floor(t);
            double angle = i*2.39996 + t*.14;
            Vec3 grain = dune(g,side,fill,radius,t*.86+.04,angle,false)
                    .add(g.axis.scale(-side*.09*g.scale));
            double flicker = Math.sin(t*Math.PI);
            g.rail(grain,grain.add(g.depth.scale(.15*g.scale)),.12,IVORY,(int)(205*flicker));
            if(i%7==0) g.m.spark(grain,.31*g.scale,GOLD,g.alpha(115*flicker));
        }
    }

    private static double moundHeight(double fill) {
        return 11*Math.pow(fill,.62);
    }

    private static Vec3 dune(Mount g,int side,double fill,double radius,double t,double a,boolean underside) {
        // Inset, uneven foot; a runnel branching off the apex lowers the actual surface.
        double apron = 1 + .045*Math.cos(3*a+.5) + .027*Math.sin(5*a);
        double h = 22.3;
        if (underside) {
            h += .63*(1-t*t);
        } else {
            double channel = Math.max(0,Math.cos(3*a + 1.8*t));
            double repose = Math.pow(Math.max(0,1-t),.86);
            h -= moundHeight(fill)*repose;
            h += Math.sin(Math.PI*t)*(.82*channel*channel + .30*Math.sin(5*a-t));
        }
        return g.at(side*h,radius*t*apron,a);
    }

    private static void stream(Mount g, RitualFrame s, double transfer) {
        // The stream holds its local direction while the bells turn over. After inversion
        // its receiving end is physically higher than the source.
        double phase = s.cancelled() ? s.elapsedTicks() : s.time();
        double travel = phase*.012 + (s.released() ? s.end()*1.3 : 0);
        double source = 22.3 - moundHeight(1-transfer);
        double receiver = -(22.3 - moundHeight(transfer));
        for (int i=0; i<84; i++) {
            double t = travel + i*.61803398875 + .025*Math.sin(i*17.13);
            t -= Math.floor(t);
            double h = source + (receiver-source)*t;
            double a = i*2.39996 + t*3.1;
            double r = (.25 + 1.04*Math.pow(Math.abs(h)/18,1.3)) * (.55 + (i%5)*.31);
            Vec3 grain = g.at(h,r,a), tail = g.at(h+.13+(i%4)*.07,r,a);
            g.rail(grain,tail,.16+(i%4)*.05,i%5==0 ? IVORY : i%3==0 ? AMBER : GOLD,238);
            if (i%7==0) g.m.spark(grain,.36*g.scale(),GOLD,g.alpha(124));
        }
    }

    private static void outflow(Mount g, double end) {
        double strength = Math.sin(Math.PI*end);
        for (int i=0; i<22; i++) {
            double t = end*1.5 + i/22.0;
            t -= Math.floor(t);
            double a = i*2.4, r = 3.4 + 3.1*t;
            Vec3 p = g.at(-22.5 - 12*t, r, a).add(UP.scale(7*t*t));
            Vec3 tip = p.add(UP.scale(.65+t));
            g.rail(p,tip,.31,IVORY,(int)(235*strength));
            g.m.spark(tip,.8,GOLD,g.alpha(190*strength));
        }
    }
}
