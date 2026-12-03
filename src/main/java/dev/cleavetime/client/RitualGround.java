package dev.cleavetime.client;

import dev.cleavetime.time.LocalTime;
import net.minecraft.world.phys.Vec3;

final class RitualGround {
    private static final int INDIGO = 0x242943, BRASS = 0x92603c, GOLD = 0xeeb466, IVORY = 0xffe8b1;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    static void draw(RitualMesh m, RitualFrame s) {
        double extent = LocalTime.HALF_SIZE * RitualFrame.smooth(s.progress() * 9);
        if (extent > .02) boundary(m, extent, s.cancelled() ? 1 - s.end() : 1);
        double ticks = s.progress() * 160;
        int locked = Math.min(8, (int)Math.floor(ticks / 20 + .000001));
        for (int i = 0; i < 8; i++) {
            double forming = RitualFrame.smooth((ticks - i * 1.2) / 12);
            if (forming < .001) continue;
            double seated = RitualFrame.smooth((s.elapsedTicks() - (i + 1) * 20 + 1) / 4);
            if (i >= locked) seated = 0;
            if (s.cancelled() && i < locked)
                seated *= 1 - RitualFrame.smooth(s.end() * locked - (locked - 1 - i));
            leaf(m, i, forming, seated);
        }
    }

    // The survey follows the edges of the actual server volume even when the staff faces diagonally.
    private static Vec3 edge(RitualMesh m, int side, double along, double inset, double y, double half) {
        double z = -half + inset;
        return switch (side) {
            case 0 -> m.survey(along, y, z);
            case 1 -> m.survey(-z, y, along);
            case 2 -> m.survey(-along, y, -z);
            default -> m.survey(z, y, -along);
        };
    }

    private static void boundary(RitualMesh m, double half, double power) {
        double scale = half / LocalTime.HALF_SIZE;
        for (int side = 0; side < 4; side++) {
            Vec3 start = edge(m, side, -half, 0, .22, half);
            Vec3 finish = edge(m, side, half, 0, .22, half);
            Vec3 axis = finish.subtract(start).normalize();
            Vec3 inward = edge(m, side, 0, 1, .22, half).subtract(start.lerp(finish,.5));
            // Ten sixteen-block divisions. Two sloping surfaces turn the ruler into a readable prism.
            for (int i = 0; i < 10; i++) {
                double a = half * (-1 + i * .2), b = half * (-1 + (i + 1) * .2);
                Vec3 x = edge(m,side,a,0,.22,half), y = edge(m,side,b,0,.22,half);
                Vec3 ridge = inward.scale(1.4*scale).add(UP.scale(1.8*scale));
                m.quad(x,y,y.add(ridge),x.add(ridge),i%2==0 ? INDIGO : 0x303349,244);
                m.line(x.add(ridge),y.add(ridge),.24*scale,GOLD,238);
                m.line(x,y,.14*scale,BRASS,218);
                m.line(x,x.add(ridge).add(inward.scale((i==5 ? 4 : 1.8)*scale)),
                        .28*scale,GOLD,240);
            }
            Vec3 corner = start.add(0,.65*scale,0);
            Vec3 spire = start.add(0,4.7*scale,0);
            Vec3 toe = corner.add(axis.scale(8*scale));
            m.quad(start, toe, spire, spire, BRASS,225);
            m.line(spire,toe,.24*scale,IVORY,230);
            m.spark(spire,.62*scale,IVORY,(int)(215*power));
            if (side == 0 || side == 2) {
                Vec3 slope = inward.scale(1.4).add(UP.scale(1.8)).normalize();
                m.inscribe(side == 0 ? "A1" : "A2",start.lerp(finish,.56)
                        .add(slope.scale(1.16*scale)),axis,slope,1.56*scale,IVORY,255);
            }
        }
    }

    // Eight independent sickles: a fluted outer rim, a pierced web, and an inward hooked tooth.
    private static void leaf(RitualMesh m, int index, double formed, double seated) {
        double angle = index * Math.PI / 4 - .06 + .09 * (1 - seated);
        double base = 19 + 2*(1 - seated) + (1 - formed)*4;
        int alpha = (int)(224*formed);
        int rim = seated > .5 ? IVORY : GOLD;
        for (int i = 0; i < 18; i++) {
            double t = i/18.0, u = (i+1)/18.0;
            Vec3 a = leafPoint(m,angle,base,t,0), b = leafPoint(m,angle,base,u,0);
            Vec3 c = leafPoint(m,angle,base,u,1), d = leafPoint(m,angle,base,t,1);
            m.quad(a,b,c,d,INDIGO,alpha);
            Vec3 lowerA = leafPoint(m,angle,base,t,3), lowerB = leafPoint(m,angle,base,u,3);
            Vec3 bevelA = lowerA.lerp(d,.32), bevelB = lowerB.lerp(c,.32);
            m.quad(a,b,lowerB,lowerA, i/3%2==0 ? 0x272b49 : 0x35405b,alpha);
            m.quad(lowerA,lowerB,bevelB,bevelA,0x47516a,alpha);
            m.line(a,b,.29,rim,alpha);
            m.line(lowerA,lowerB,.19,BRASS,alpha);
            if (i == 4 || i == 13) {
                m.line(a,lowerB,.32,GOLD,alpha);
                m.line(a.lerp(b,.29),lowerB,.14,IVORY,alpha);
            }
            m.line(d,c,.19,BRASS,alpha);
            Vec3 hook = leafPoint(m,angle,base,t,2), end = leafPoint(m,angle,base,u,2);
            m.line(hook,end,.37,rim,alpha);
            if (i % 6 == 0 || i == 17) m.line(d,hook,.40,BRASS,alpha);
        }
        Vec3 seat = leafPoint(m,angle,base,.88,2);
        Vec3 knuckle = leafPoint(m,angle,base,.76,3);
        Vec3 jewel = knuckle.add(0,-.32-.83*seated,0);
        Vec3 left = leafPoint(m,angle,base,.73,3);
        Vec3 right = leafPoint(m,angle,base,.79,3);
        m.quad(left,knuckle.add(0,.85,0),right,jewel,seated>.5 ? 0xebbd77 : 0x506a85,alpha);
        m.line(jewel,knuckle.add(0,.85,0),.22,rim,alpha);
        if (seated>.01) {
            m.glow(left,right,1.60,GOLD,(int)(58*seated*formed));
            m.spark(jewel,.42+.73*seated,IVORY,(int)(alpha*seated));
        }
        m.spark(seat,.40+.25*seated,rim,(int)(alpha*(.45+.55*seated)));
        double markT = index == 0 ? .80 : .5;
        mark(m,Integer.toString(index+1),angle,base,markT,1.60,rim,alpha);
        if (index == 0) mark(m,"B",angle,base,.46,1.67,IVORY,alpha);
    }

    private static Vec3 leafPoint(RitualMesh m, double angle, double y, double t, int rail) {
        double swell = Math.sin(Math.PI*t);
        double outer = 54 + 5*swell;
        double inset = switch (rail) {
            case 0 -> 0;
            case 1 -> .3 + 4.25*swell;
            case 2 -> .35 + 8.4*swell + 3.7*t*t*t;
            default -> .16 + .80*swell;
        };
        double height = y+2.6*swell+1.3*(t-.5)-.36*inset;
        if (rail == 3) height -= .25+2*swell;
        return RitualSky.polar(m,outer-inset,angle+(t-.5)*.705,height);
    }

    private static void mark(RitualMesh m, String key, double angle, double base, double t,
                             double height, int color, int alpha) {

        Vec3 center = leafPoint(m,angle,base,t,0).lerp(leafPoint(m,angle,base,t,1),.57);
        Vec3 tangent = leafPoint(m,angle,base,t+.001,0).subtract(leafPoint(m,angle,base,t-.001,0));
        Vec3 up = leafPoint(m,angle,base,t,0).subtract(leafPoint(m,angle,base,t,1));
        RitualSky.engrave(m,key,center,tangent,up,height,color,alpha);
    }
}
