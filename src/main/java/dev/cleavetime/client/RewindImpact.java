package dev.cleavetime.client;

import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;

/** The last tick of the clock, held as a broken dial before its parts fly apart. */
final class RewindImpact {
    private static final double TAU = 2 * Math.PI;
    private static final double HOLD = 2.2;
    private static final double END = RewindFinale.DURATION - RewindFinale.IMPACT_TICK;
    private static final int INK = 0x151a31, ENAMEL = 0x25435a, COPPER = 0xb06c37;
    private static final int GOLD = 0xffc369, IVORY = 0xfff6d9, ICE = 0xb9eaf2;
    private record Fracture(double angle, double reach, double width, int enamel) {}
    private static final Fracture[] FRACTURES = {
            new Fracture(.27, 101, 20, IVORY), new Fracture(1.28, 66, 11, ICE),
            new Fracture(2.44, 59, 13, GOLD), new Fracture(3.30, 95, 18, IVORY),
            new Fracture(4.18, 47, 8, ICE), new Fracture(5.63, 69, 12, GOLD)
    };

    private record Plane(Vec3 center, Vec3 x, Vec3 y) {
        Vec3 at(double u, double v) {
            return center.add(x.x*u + y.x*v, x.y*u + y.y*v, x.z*u + y.z*v);
        }
    }

    private static double waveTravel(double tick) {
        return Math.clamp((tick-HOLD)/(END-HOLD),0,1);
    }

    static void draw(RitualMesh mesh, double tick, ParticleStatus detail) {
        if (tick < 0 || tick >= END) return;
        Vec3 core = mesh.p(0, RewindFinale.FOCUS_Y, 0);
        double travel = waveTravel(tick);
        double spread = 1 - (1 - travel)*(1 - travel);
        double fade = 1 - RitualFrame.smooth((travel - .4) / .6);
        if (travel > 0) {
            pressure(mesh, spread, fade, detail);
            flyingPieces(mesh, core, travel, spread, fade, detail);
        }
        Vec3 sight = mesh.fromEye(core).normalize();
        if (sight.lengthSqr() < .5) return;
        Vec3 side = sight.cross(new Vec3(0, 1, 0)).normalize();
        if (side.lengthSqr() < .5) side = mesh.right();
        Plane dial = new Plane(core, side, side.cross(sight));
        // The cel sits at the actual focus. Its silhouette reads from either side of the formation.
        // Limit its angular size when a flying player puts their eye right against the spindle.
        double scale = Math.min(1, mesh.fromEye(core).length() / 65);
        double flare = 1 - RitualFrame.smooth(travel/.71);
        if (flare > 0) {
            for (Fracture fracture : FRACTURES) fracture(mesh, dial, sight, scale, fracture, spread, flare);
        }
        for (int hour = 0; hour < 12; hour++) {
            chapter(mesh, dial, sight, scale, hour, spread, fade);
        }
        double handLife = 1 - RitualFrame.smooth(travel / .67);
        if (handLife > 0) {
            needle(mesh, dial, sight, scale, .49 - 1.08*spread, 80, 32, 4.0, handLife, IVORY);
            needle(mesh, dial, sight, scale, 2.57 + .85*spread, 38, 11, 4.0, handLife, GOLD);
            Vec3 pivot = core.subtract(sight.scale(.55*scale));
            Plane pin = new Plane(pivot, dial.x.scale(scale), dial.y.scale(scale));
            mesh.quad(pin.at(-3.5,0), pin.at(0,4.3), pin.at(3.5,0), pin.at(0,-4.3), IVORY, (int)(255*handLife));
            mesh.spark(pivot, 7*scale, GOLD, (int)(165*handLife));
        }
    }

    // Each lance has a notched flank and an unlit split down its length. The big opposing
    // facets give the strike a direction even at a distance or with screen effects disabled.
    private static void fracture(RitualMesh mesh, Plane dial, Vec3 sight, double scale,
                                 Fracture fracture, double spread, double life) {
        double angle = fracture.angle + .19*spread*Math.sin(2*fracture.angle);
        Vec3 out = dial.x.scale(Math.cos(angle)).add(dial.y.scale(Math.sin(angle)));
        Vec3 side = dial.y.scale(Math.cos(angle)).subtract(dial.x.scale(Math.sin(angle)));
        double turn = spread*1.15*Math.cos(3*fracture.angle);
        side = side.scale(Math.cos(turn)).add(sight.scale(Math.sin(turn)));
        Vec3 root = dial.center.add(out.scale((3 + 35*spread)*scale))
                .add(sight.scale((4 + 13*spread*Math.sin(fracture.angle))*scale));
        double w = fracture.width*(.25 + .75*life*life)*(1-.36*spread);
        double reach = fracture.reach*(1 + .29*spread);
        Plane cut = new Plane(root,out.scale(scale),side.scale(scale));
        Vec3 bed = cut.at(0,-.65*w), joint = cut.at(.23*reach,1.06*w);
        Vec3 fork = cut.at(.41*reach,.08*w), tip = cut.at(reach,.87*w);
        Vec3 notch = cut.at(.53*reach,-.24*w), lip = cut.at(.29*reach,-.11*w);
        int alpha = (int)(255*life);
        mesh.quad(bed,joint,cut.at(.32*reach,.83*w),lip,fracture.enamel,alpha);
        mesh.quad(lip,fork,tip,notch,fracture.enamel,alpha);
        mesh.quad(bed,lip,notch,cut.at(.17*reach,-1.02*w),COPPER,alpha);
        mesh.quad(joint,cut.at(.39*reach,1.75*w),cut.at(.32*reach,.83*w),cut.at(.32*reach,.83*w),IVORY,alpha);
        mesh.quad(cut.at(.40*reach,-.49*w),cut.at(.53*reach,-.38*w),
                cut.at(.84*reach,-.66*w),cut.at(.84*reach,-.66*w),GOLD,alpha);
        mesh.haze(joint,fork,cut.at(.49*reach,.92*w),cut.at(.25*reach,1.5*w),
                fracture.enamel,(int)(122*life),0);
        mesh.glow(fork,tip,2*scale,fracture.enamel,(int)(174*life));
    }

    /** One piece of enamel, a bright broken rim and a standing hour baton. */
    private static void chapter(RitualMesh mesh, Plane dial, Vec3 sight, double scale, int hour,
                                double spread, double fade) {
        double angle = Math.PI/2 - TAU*hour/12;
        double offset = (hour*7 % 11)/10.0;
        double sign = hour % 3 == 0 ? -1 : 1;
        Vec3 radial = dial.x.scale(Math.cos(angle)).add(dial.y.scale(Math.sin(angle)));
        Vec3 tangent = dial.y.scale(Math.cos(angle)).subtract(dial.x.scale(Math.sin(angle)));
        double split = Math.sin(angle - .44) > 0 ? 1 : -1;
        Vec3 center = dial.at(-2.5*split*scale, 3.4*split*scale)
                .add(radial.scale(scale*(25 + 4*offset + spread*(25 + 32*offset))))
                .add(tangent.scale(sign*spread*(4 + 8*offset)*scale))
                .add(sight.scale((offset - .5)*35*spread*scale)).add(0, -7*spread*spread*scale, 0);
        double spin = sign*spread*(.65 + 1.3*offset), tilt = sign*spread*(.5 + offset);
        Vec3 along = tangent.scale(Math.cos(spin)).add(radial.scale(Math.sin(spin)));
        Vec3 across = radial.scale(Math.cos(spin)).subtract(tangent.scale(Math.sin(spin)));
        double size = scale*(1 - .55*spread);
        Plane chip = new Plane(center, along.scale(size),
                across.scale(Math.cos(tilt)*size).add(sight.scale(Math.sin(tilt)*size)));
        int alpha = (int)(255*fade);
        double gap = hour%3 == 0 ? .72 : 1;
        double width = 6.2*gap;
        Vec3 left = chip.at(-width, 1.3), crown = chip.at(-.9, 2.4), right = chip.at(width, 1.1);
        Vec3 heel = chip.at(-width*.82, -5.3 - 2*offset), toe = chip.at(width*.68, -4.8);
        if (spread > 0) {
            Vec3 wake = radial.scale(-spread*(14 + 9*offset)*scale).add(sight.scale(3*spread*scale));
            mesh.haze(heel, toe, toe.add(wake), heel.add(wake.scale(.76)), hour%3 == 0 ? ICE : GOLD,
                    (int)(148*fade),0);
        }
        mesh.quad(left, crown, toe, heel, hour%3 == 0 ? COPPER : ENAMEL, alpha);
        mesh.quad(crown, right, toe, toe, INK, alpha);
        mesh.quad(left, crown, chip.at(-.9,.9), chip.at(-width,-.18), IVORY, alpha);
        mesh.quad(crown, right, chip.at(width,-.15), chip.at(-.9,.9), GOLD, alpha);
        Vec3 lift = sight.scale(-.16*scale);
        double baton = hour%3 == 0 ? 1.25 : .78;
        mesh.quad(chip.at(-baton,.4).add(lift), chip.at(baton,.4).add(lift),
                chip.at(.42,-6.2).add(lift), chip.at(-.5,-6.2).add(lift), IVORY, alpha);

        // An uneven spray of splinters picks out the fracture and carries its direction past the dial.
        double length = 7 + 24*offset;
        Vec3 root = chip.at(-width*.75, 3.2 + 6*spread);
        Vec3 edge = chip.at(-width*.75 + 2.1, 4.1 + 6*spread);
        Vec3 tip = chip.at(-width*.75 - 3.6, length + 11*spread);
        mesh.quad(root, edge, tip, tip, hour%3 == 0 ? ICE : GOLD, alpha);
        if (hour%3 == 1) {
            Vec3 far = chip.at(width*.55 + 5.4, length*1.55 + 6);
            mesh.quad(chip.at(width*.48,7), chip.at(width*.68,8), far, far, IVORY, alpha);
        }
    }

    /** A tapered, split-colour clock hand. The dark counterweight cuts into the light face. */
    private static void needle(RitualMesh mesh, Plane dial, Vec3 sight, double scale, double angle,
                               double length, double tail, double width, double life, int enamel) {
        Vec3 run = dial.x.scale(Math.cos(angle)).add(dial.y.scale(Math.sin(angle)));
        Vec3 across = dial.y.scale(Math.cos(angle)).subtract(dial.x.scale(Math.sin(angle)));
        Plane hand = new Plane(dial.center.subtract(sight.scale(.35*scale)), run.scale(scale), across.scale(scale));
        Vec3 back = hand.at(-tail,0), tip = hand.at(length,0), waist = hand.at(6,0);
        int alpha = (int)(255*life);
        mesh.quad(back, hand.at(7,width), tip, waist, enamel, alpha);
        mesh.quad(back, waist, tip, hand.at(7,-width), COPPER, alpha);
        mesh.quad(hand.at(-tail*.73,0), hand.at(-tail*.32,width*.66),
                hand.at(1,0), hand.at(-tail*.32,-width*.66), INK, alpha);
        mesh.glow(hand.at(12,width*.77), tip, .62*scale, IVORY, (int)(190*life));
    }

    private static void flyingPieces(RitualMesh mesh, Vec3 core, double travel, double spread, double fade,
                                     ParticleStatus detail) {
        int count = detail == ParticleStatus.ALL ? 29 : detail == ParticleStatus.DECREASED ? 17 : 7;
        for (int i=0; i<count; i++) {
            double angle = 2.39996*i;
            double lift = Math.sin(i*5.31)*32 + 7;
            double throwLength = 21 + 49*((i*11)%23)/22.0;
            Vec3 flight = mesh.right().scale(Math.cos(angle)*throwLength)
                    .add(mesh.forward().scale(Math.sin(angle)*throwLength)).add(0,lift,0);
            Vec3 head = core.add(flight.scale(spread)).add(0,-9*travel*travel,0);
            Vec3 along = flight.normalize();
            Vec3 tangent = mesh.right().scale(-Math.sin(angle)).add(mesh.forward().scale(Math.cos(angle)));
            double spin = angle + travel*(3+i%4);
            Vec3 side = tangent.scale(Math.cos(spin)).add(along.cross(tangent).scale(Math.sin(spin)));
            double width = .64 + (i%4)*.34;
            Vec3 tail = head.subtract(along.scale(2.6 + i%6));
            Vec3 left = tail.add(side.scale(width)), right = tail.subtract(side.scale(width*.7));
            Vec3 ridge = tail.add(along.cross(side).scale(width*.9));
            int enamel = i%3 == 0 ? ICE : GOLD;
            int alpha = (int)(250*fade*Math.min(1,12*spread));
            mesh.quad(left,ridge,head,head,enamel,alpha);
            mesh.quad(ridge,right,head,head,i%3 == 0 ? ENAMEL : COPPER,alpha);
            mesh.shaft(tail.subtract(flight.scale(.16*spread)),head,.09,width,enamel,0,alpha);
        }
    }

    /** Torn, tilted wave fronts peel back in world space, exposing the ground between them. */
    private static void pressure(RitualMesh mesh, double spread, double fade, ParticleStatus detail) {
        int panels = detail == ParticleStatus.MINIMAL ? 5 : 8;
        double radius = 10 + 76*spread;
        double strength = fade*Math.min(1,spread*8);
        for (int panel = 0; panel < panels; panel++) {
            double start = TAU*panel/panels + .10 + .08*Math.sin(panel*8.7);
            double arc = TAU/panels*(.48 + .16*(panel%3))*(1-.15*spread);
            double lift = (panel%3 - 1)*8*spread;
            double depth = (8 + 6*(panel%3))*(1.04 - .30*spread);
            double altitude = RewindFinale.FOCUS_Y*(1-.56*spread) + lift;
            for (int j = 0; j < 4; j++) {
                double a = start + arc*j/4, b = start + arc*(j+1)/4;
                double u = Math.sin(Math.PI*j/4), v = Math.sin(Math.PI*(j+1)/4);
                double y0 = altitude + radius*.14*Math.cos(a+.65) + u*depth*.72;
                double y1 = altitude + radius*.14*Math.cos(b+.65) + v*depth*.72;
                Vec3 p = RitualSky.polar(mesh, radius, a, y0), q = RitualSky.polar(mesh, radius, b, y1);
                Vec3 heel = RitualSky.polar(mesh, radius - depth*(.55+u), a-.09, y0 - depth*(.2+u));
                Vec3 toe = RitualSky.polar(mesh, radius - depth*(.55+v), b-.09, y1 - depth*(.2+v));
                int crest = panel%3 == 0 ? ICE : IVORY;
                mesh.haze(p,q,toe,heel,panel%3 == 0 ? ENAMEL : COPPER,(int)(231*strength),(int)(43*strength));
                mesh.haze(p,q,q.lerp(toe,.34),p.lerp(heel,.34),crest,(int)(253*strength),(int)(129*strength));
                mesh.glow(p,q,1.65,crest,(int)(201*strength));
                if (j == 2) {
                    Vec3 tip = RitualSky.polar(mesh, radius+depth*.46, b+.08, y1 + depth*.62);
                    mesh.veil(p,q,tip,tip,crest,(int)(210*strength));
                }
            }
        }
    }

    private RewindImpact() {}
}
