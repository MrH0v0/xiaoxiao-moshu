package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

final class RitualSky {
    private static final double TAU = 2*Math.PI;
    private static final Vec3 UP = new Vec3(0,1,0);
    private static final int ENAMEL = 0x242d4b, NIGHT = 0x343956, BRASS = 0xa37140;
    private static final int GOLD = 0xf2bd71, IVORY = 0xffeac2, ICE = 0x8edbe0;

    static void draw(RitualMesh m, RitualFrame s) {
        double show = RitualFrame.smooth(s.progress()*4.5);
        if (show <= .001) return;
        dial(m,s,(int)(242*show));
        double crown = RitualFrame.smooth((s.progress()-.06)*3.8);
        if (crown > .001) {
            wing(m,s,-1,crown);
            wing(m,s,1,crown);
        }
    }

    static Vec3 polar(RitualMesh m, double radius, double angle, double height) {
        return m.p(radius*Math.cos(angle),height,radius*Math.sin(angle));
    }

    static void engrave(RitualMesh m, String key, Vec3 center, double angle, double slope,
                        double height, int color, int alpha) {
        Vec3 radial = m.right().scale(Math.cos(angle)).add(m.forward().scale(Math.sin(angle)));
        Vec3 tangent = m.forward().scale(Math.cos(angle)).subtract(m.right().scale(Math.sin(angle)));
        engrave(m,key,center,tangent,radial.add(UP.scale(slope)),height,color,alpha);
    }

    static void engrave(RitualMesh m, String key, Vec3 center, Vec3 across, Vec3 up,
                        double height, int color, int alpha) {
        Vec3 normal = across.cross(up).normalize();
        if (normal.dot(center)>0) normal = normal.scale(-1);
        m.inscribe(key,center.add(normal.scale(.18)),across,up,height,color,alpha);
    }

    private static void dialMark(RitualMesh m, String key, double t, double phase, double height, int alpha) {
        Vec3 center = track(m,t,1.45,phase);
        Vec3 tangent = track(m,t+.001,1.45,phase).subtract(track(m,t-.001,1.45,phase));
        Vec3 up = track(m,t,2.45,phase).subtract(center);
        engrave(m,key,center,tangent,up,height,IVORY,alpha);
    }

    // The rim climbs as it winds back twenty seconds. Its projection always clears the glass.
    private static double bearing(double t, double phase) { return phase - TAU*1.06*t; }

    private static Vec3 track(RitualMesh m, double t, double offset, double phase) {
        double a = bearing(t,phase);
        double radius = 50 - 14*t + offset;
        return polar(m,radius,a,40 + 8*t + 4*Math.sin(a) + .32*offset);
    }

    private static void dial(RitualMesh m, RitualFrame s, int alpha) {
        // Freeze the reference sector at release; the hand then traverses the full twenty-second scale.
        double clock = s.elapsedTicks();
        double phase = -.67 + (clock%2400)*TAU/2400;
        double sweep = s.released() ? RitualFrame.smooth((s.end()-.035)/.55) : 0;
        for (int i = 0; i < 100; i++) {
            double t = i/100.0, u = (i+1)/100.0;
            Vec3 a = track(m,t,0,phase), b = track(m,u,0,phase);
            Vec3 c = track(m,u,2.9,phase), d = track(m,t,2.9,phase);
            int face = i/25%2 == 0 ? ENAMEL : NIGHT;
            m.quad(a,b,c,d,face,alpha);
            m.quad(d,c,c.add(0,-.82,0),d.add(0,-.82,0),BRASS,alpha);
            m.line(a,b,.21,t<sweep ? ICE : GOLD,alpha);
            m.line(d,c,.32,GOLD,alpha);
            if (t < sweep) m.glow(a,b,.72,ICE,alpha/3);
        }
        for (int i=0; i<=20; i++) {
            double t = i/20.0;
            boolean major = i%5 == 0;
            Vec3 pin = track(m,t,major ? 4.25 : 3.45,phase);
            m.line(track(m,t,2.30,phase),pin,major ? .44 : .23,GOLD,alpha);
            if (major && i>0) {
                // The numeral sits just before the graduation so the tick never bisects the glyph.
                double before = t-.009;
                dialMark(m,Integer.toString(i),before,phase,1.5,alpha);
                m.spark(pin,.50,GOLD,alpha);
            }
        }
        dialMark(m,"C",.13,phase,1.82,alpha);
        Vec3 tip = track(m,sweep,-1.45,phase);
        double back = Math.max(0,sweep-.009);
        // A radial needle on the live datum, with short shoulders pointing back along the track.
        Vec3 top = track(m,sweep,4.7,phase);
        m.line(tip,top,.48,IVORY,alpha);
        m.line(tip,track(m,back,.45,phase),.39,GOLD,alpha);
        m.spark(top,.83,ICE,alpha);
    }

    // The two opposing doors occupy sectors of a crown. Their foiled vaults are hollow through the middle.
    private static void wing(RitualMesh m, RitualFrame s, int side, double formed) {
        boolean active = side < 0 ? s.released() : s.cancelled();
        double motion = active ? (side < 0 ? .30+.70*RitualFrame.smooth(s.end()/.43) : RitualFrame.smooth(s.end())) : 0;
        double center = side<0 ? Math.PI : 0;
        double radius = 46 + (side<0 ? 9 : -4)*motion;
        // The verdict arches open beneath the horizontal clock that caps the entire formation.
        double y = 57 + (side<0 ? 2 : -6)*motion;
        int alpha = (int)(240*formed);
        int flame = active ? (side<0 ? ICE : 0xffaa61) : GOLD;
        for (int i=0; i<48; i++) {
            double t = i/48.0, u = (i+1)/48.0;
            Vec3 a = crown(m,center,radius,y,t,0), b = crown(m,center,radius,y,u,0);
            Vec3 c = crown(m,center,radius,y,u,1), d = crown(m,center,radius,y,t,1);
            Vec3 e = crown(m,center,radius,y,t,2), f = crown(m,center,radius,y,u,2);
            m.quad(a,b,c,d,ENAMEL,alpha);
            m.quad(a,b,b.add(0,-.85,0),a.add(0,-.85,0),BRASS,alpha);
            m.line(a,b,.38,GOLD,alpha);
            m.line(d,c,.29,IVORY,alpha);
            m.line(e,f,.56,GOLD,alpha);
            if (active && t<motion) m.glow(d,c,1.3,flame,alpha/2);
        }
        // Five pointed openings share their springers. The central light has the tallest finial.
        for (int bay = 0; bay < 5; bay++) {
            double middle = (bay+.5)/5;
            double phi = center+(middle-.5)*1.89;
            Vec3 tangent = m.forward().scale(Math.cos(phi)).subtract(m.right().scale(Math.sin(phi)));
            Vec3 floor = crown(m,center,radius,y,middle,1);
            Vec3 roof = crown(m,center,radius,y,middle,2);
            Vec3 cusp = floor.lerp(roof,.62);
            double halfGem = 1.5*Math.sin(Math.PI*middle);
            Vec3 waist = cusp.lerp(roof,.47);
            Vec3 left = waist.subtract(tangent.scale(halfGem));
            Vec3 right = waist.add(tangent.scale(halfGem));
            for (int fork : new int[]{-1,1}) {
                Vec3 spring = crown(m,center,radius,y,middle+fork*.10,1);
                double kneeT = middle+fork*.065;
                Vec3 knee = crown(m,center,radius,y,kneeT,1).lerp(crown(m,center,radius,y,kneeT,2),.37);
                Vec3 bifurcation = spring.lerp(knee,.48);
                Vec3 shoulder = crown(m,center,radius,y,middle+fork*.043,2);
                Vec3 jewelSide = fork < 0 ? left : right;
                // A wedge is wide at the foot and forks into a pointed arch and an outer flying rib.
                m.quad(spring,knee,cusp,knee.add(0,-1.0,0),BRASS,alpha);
                m.line(spring,knee,.52,GOLD,alpha);
                m.line(knee,cusp,.39,IVORY,alpha);
                m.line(bifurcation,shoulder,.32,GOLD,alpha);
                m.line(cusp,jewelSide,.29,GOLD,alpha);
                m.line(jewelSide,roof,.33,IVORY,alpha);
            }
            Vec3 finial = roof.add(0,bay == 2 ? 4.2 : 1.7,0);
            m.quad(left,finial,right,waist,BRASS,alpha);
            m.line(roof,finial,.29,IVORY,alpha);
            if (bay==2) {
                Vec3 innerLeft = waist.lerp(left,.56), innerRight = waist.lerp(right,.56);
                m.quad(cusp.lerp(waist,.30),innerLeft,roof.lerp(waist,.33),innerRight,0x4884a5,alpha);
                m.glow(roof,finial,1.8,GOLD,alpha/2);
                m.spark(finial,1.1,IVORY,alpha);
            }
        }
        Vec3 seat = crown(m,center,radius,y,.5,0).lerp(crown(m,center,radius,y,.5,1),.51);
        engrave(m,side<0 ? "D1" : "D2",seat,center,.42,2.48,active ? flame : IVORY,alpha);
    }

    private static Vec3 crown(RitualMesh m,double center,double radius,double y,double t,int rail) {
        double a = center + (t-.5)*1.89;
        double swell = Math.sin(Math.PI*t);
        double flare = 4.5*Math.pow(swell,2);
        double foot = radius + 4*(1-swell);
        double width = .23 + 5.5*swell;
        return switch (rail) {
            case 0 -> polar(m,foot,a,y+flare);
            case 1 -> polar(m,foot+width,a,y+flare+.42*width);
            default -> polar(m,foot+width+8.5*swell,a,y+flare+9*swell);
        };
    }
}
