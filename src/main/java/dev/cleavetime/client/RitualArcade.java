package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

/** Forked bearings below the eight time-lock leaves. Their openings are empty space. */
final class RitualArcade {
    static final double FOOT_RADIUS = 20.5;
    private static final int INDIGO = 0x272840, SHADOW = 0x2b2023, BRONZE = 0x956137;
    private static final int OCHRE = 0xbd8249, COPPER = 0x70452f, GOLD = 0xe5a65b, PALE = 0xffce78;
    private static final double[] SHOE_X = {-1.5, 1.5, 2.05, 2.05, 1.5, -1.5, -2.05, -2.05};
    private static final double[] SHOE_Z = {-1.05, -1.05, -.48, .48, 1.05, 1.05, .48, -.48};

    static void draw(RitualMesh m, RitualFrame s) {
        double formed = RitualFrame.smooth(s.progress() * 4.8);
        if (s.cancelled()) formed *= 1 - RitualFrame.smooth(s.end() / .82);
        if (formed < .025) return;

        for (int i = 0; i < 8; i++) {
            // Every fork stands between adjacent leaves. Each tine points to one leaf.
            double bearing = bearing(i);
            Vec3 out = m.right().scale(Math.cos(bearing)).add(m.forward().scale(Math.sin(bearing)));
            Vec3 across = m.forward().scale(Math.cos(bearing)).subtract(m.right().scale(Math.sin(bearing)));
            Vec3 foot = m.p(0, .17, 0).add(out.scale(FOOT_RADIUS));
            int alpha = (int)(245 * formed);
            shoe(m, foot, out, across, formed, alpha);
            for (int side : new int[]{-1, 1}) {
                int leaf = side < 0 ? i : (i + 1) % 8;
                double seated = RitualFrame.smooth((s.elapsedTicks() - (leaf + 1) * 20 + 1) / 5);
                wing(m, foot, out, across.scale(side), formed, seated, s, alpha);
            }
        }
    }

    private static void shoe(RitualMesh m, Vec3 foot, Vec3 out, Vec3 across, double formed, int alpha) {
        Vec3 toe = foot.add(0, .22 * formed, 0), lip = foot.add(0, .35 * formed, 0);
        Vec3 shoulder = foot.add(0, .93 * formed, 0), cap = foot.add(0, 1.20 * formed, 0);
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            Vec3 a = across.scale(SHOE_X[i]).add(out.scale(SHOE_Z[i]));
            Vec3 b = across.scale(SHOE_X[j]).add(out.scale(SHOE_Z[j]));
            Vec3 c = cap.add(b.scale(.79)), d = cap.add(a.scale(.79));
            Vec3 e = toe.add(a.scale(1.08)), f = toe.add(b.scale(1.08));
            Vec3 g = lip.add(a.scale(.94)), h = lip.add(b.scale(.94));
            Vec3 p = shoulder.add(a.scale(.84)), q = shoulder.add(b.scale(.84));
            m.chased(foot.add(a), foot.add(b), f, e, INDIGO, alpha);
            m.chased(e, f, h, g, OCHRE, alpha);
            m.chased(g, h, q, p, i % 2 == 0 ? COPPER : BRONZE, alpha);
            m.chased(p, q, c, d, BRONZE, alpha);
            m.chased(d, c, cap, cap, COPPER, alpha);
            if (i == 0 || i == 4) {
                // Two bronze cheeks leave a recessed, ember-lit keyway in the wide face.
                Vec3 lower = g.lerp(h,.5), upper = p.lerp(q,.5);
                Vec3 bias = out.scale(i == 0 ? -.035 : .035);
                Vec3 center = lower.lerp(upper,.53).add(bias);
                Vec3 l = center.subtract(across.scale(.67)), r = center.add(across.scale(.67));
                m.quad(l, upper.add(bias), r, lower.add(bias), SHADOW, alpha);
                m.shaft(l.lerp(r,.18),l.lerp(r,.82),.16,.05,GOLD,alpha/2,alpha/3);
            }
        }
    }

    // A radial extrusion of a split lancet. The broad face is turned toward the caster,
    // and both walls of the opening have a return, visible when the caster walks past it.
    private record Section(Vec3 rim, Vec3 crest, Vec3 bore, Vec3 backRim, Vec3 backBore) {}

    private static void wing(RitualMesh m, Vec3 foot, Vec3 out, Vec3 side, double formed,
                             double seated, RitualFrame s, int alpha) {
        double recoil = s.released() ? Math.exp(-7 * s.end()) * Math.cos(11 * s.end()) : 0;
        Vec3 hinge = foot.add(side.scale(.63)).add(0, 1.0 * formed, 0);
        Section[] previous = new Section[2];
        for (int n = 0; n <= 10; n++) {
            double t = n / 10.0;
            double arc = Math.sin(Math.PI * t);
            double rise = 15.6 * t + 1.95 * arc - (1 - seated) * t * t - 1.6 * recoil * t;
            Vec3 center = hinge.add(out.scale(13.9 * t * t + 1.7 * arc))
                    .add(side.scale(formed * (5.9 * t * t + 1.15 * arc)))
                    .add(0, formed * rise, 0);
            double width = .86 * (1 - t) + 1.54 * arc + .085 * t;
            // Two pierced windows meet at a cast collar just above midspan.
            double window = t <= .6 ? Math.sin(Math.PI * t / .6)
                    : Math.sin(Math.PI * (t - .6) / .4);
            double hollow = width * .66 * window;
            Vec3 depth = out.scale(.58 + .75 * arc);
            for (int k = 0; k < 2; k++) {
                double sign = k == 0 ? -1 : 1;
                Vec3 a = center.add(side.scale(sign * width));
                Vec3 b = center.add(side.scale(sign * hollow));
                // A raised arris splits the front into a sloping brass face and an enamel flute.
                Vec3 crest = a.lerp(b,.39).subtract(out.scale(.20 + .28 * arc));
                Section end = new Section(a, crest, b, a.add(depth), b.add(depth));
                if (n > 0) {
                    Section start = previous[k];
                    boolean lit = sign * (side.x + side.z * .47) > 0;
                    m.chased(start.rim, a, crest, start.crest, lit ? OCHRE : BRONZE, alpha);
                    m.chased(start.crest, crest, b, start.bore, lit ? COPPER : INDIGO, alpha);
                    m.chased(start.backBore, end.backBore, end.backRim, start.backRim, SHADOW, alpha);
                    m.chased(start.rim, start.backRim, end.backRim, a, COPPER, alpha);
                    m.chased(start.bore, b, end.backBore, start.backBore, lit ? BRONZE : COPPER, alpha);
                    if (n == 3 || n == 8) {
                        Vec3 from = start.crest.lerp(crest,.20), to = start.crest.lerp(crest,.79);
                        m.line(from, to, .10, GOLD, alpha);
                    }
                }
                previous[k] = end;
            }
            if (n == 6) {
                // The pin passes through the solid bridge between the two cutouts.
                Vec3 pin = center.subtract(out.scale(.74));
                Vec3 top = pin.add(0,.61 * formed,0), bottom = pin.add(0,-.61 * formed,0);
                Vec3 left = pin.subtract(side.scale(.42)), right = pin.add(side.scale(.42));
                Vec3 point = pin.subtract(out.scale(.32));
                m.chased(left, top, point, point, OCHRE, alpha);
                m.chased(top, right, point, point, GOLD, alpha);
                m.chased(right, bottom, point, point, COPPER, alpha);
                m.chased(bottom, left, point, point, BRONZE, alpha);
                if (seated > .01) {
                    Vec3 seam = point.lerp(top,.68);
                    int glow = (int)(alpha * seated * (s.released() ? .83 : .47));
                    m.shaft(point,seam,.34,.10,PALE,glow,glow/2);
                }
            }
        }
    }

    static double bearing(int station) { return (station + .5) * Math.PI / 4; }

    private RitualArcade() {}
}
