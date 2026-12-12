package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cleavetime.ea.EaRift;
import net.minecraft.world.phys.Vec3;

/** Three wind lips peel away from different depths on the travelling jet. */
record EaStorm(Vec3 origin, Vec3 axis, Vec3 right, Vec3 up, double age, double front, double seed, double power) {
    private static final double[] LIP = {-1, -.39, -.12, .012, .13, .53, 1};
    private static final double[] OPACITY = {0, .49, .89, .97, .73, .34, 0};
    private static final int[] COLORS = {0x380b27, 0x671130, 0xcc2843, 0xffc3a0, 0xf14a48, 0x8f193a, 0x410d2a};
    private static final double[] RADIUS = {1.00, .76, .46};
    private static final double[] BEARING = {2.42, -.48, 1.28};
    private static final double[] SWEEP = {2.73, -2.10, 1.64};

    private double start() { return Math.max(.85, EaRift.front(age - 16,power)); }
    private double duration() { return 1 - smooth((age - EaRift.TRAVEL_TICKS) / 4.5); }
    private double localAge(double d) { return age - d * EaRift.TRAVEL_TICKS / EaRift.range(power); }

    private double span(double d) {
        double travel = Math.max(0, d - 1.25);
        // Near air reaches its full radius behind the nose. Its apparent angle then shrinks with distance.
        double flare = .075 + 1.05 * travel / (1 + .11 * travel);
        double since = localAge(d);
        double pulse = .78 + .36 * bell((since - 2.6) / 1.65) + .17 * bell((since - 7.7) / 2.0);
        return flare * pulse * (.70 + .30 * smooth((d - 5) / 18))
                * (.035 + .965 * smooth((front - d) / Math.min(5.1, .30 * front + .35)));
    }

    private Fold section(double d, int layer) {
        double sign = layer == 1 ? -1 : 1;
        // A lip turns across the jet as the front passes its station, then trails behind.
        // Letting the angle run on with distance stacks complete hoops when sighting along the sword.
        double since = localAge(d);
        double wind = .37 * Math.sin(.17 * age + .13 * seed) + .047 * Math.clamp(since, 0, 16);
        double angle = BEARING[layer] + SWEEP[layer] * (d / (d + 13) - .38) - sign * wind
                + .19 * Math.sin(.25*d - .36*age + layer + seed * .21);
        Vec3 radial = right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
        Vec3 around = radial.cross(axis);
        double r = span(d) * RADIUS[layer] * (1 + .15 * Math.sin(.41*d - .49*age + layer) + .075 * Math.sin(.83*d - .57*age - layer));
        double split = .61 * Math.sin(d * (.65 + layer*.09) - age * (.99 + layer*.14) + .37*seed + layer)
                + .39 * Math.sin(d*.30 - age*.39 + layer*2.3);
        double station = switch (layer) {
            case 0 -> 6.2;
            case 1 -> 3.9;
            default -> 1.85;
        };
        double opening = (.025 + .975 * smooth((split + .22) / .52)) * bell((since - station) / (4.8 - layer * .75));
        double presence = smooth((d - .75) / 1.4) * (1 - smooth((localAge(d) - 9.0) / 7.0));
        // As the front travels, compressed air leaves the muzzle and crosses the landscape.
        presence *= 1 - (.28 + .72 * smooth((localAge(d) - 1.45) / 4.1)) * (1 - smooth((d - 5) / 18));
        double nose = smooth((front - d) / 1.05);
        Vec3 lean = right.scale(.13*r*Math.sin(.19*d - .25*age + layer))
                .add(up.scale(.085*r*Math.cos(.23*d - .31*age)));
        return new Fold(origin.add(axis.scale(d)).add(lean), radial, around, r, sign,
                presence * nose * opening, .66 + .31 * Math.sin(d*.61 - age*.79 + layer));
    }

    Vec3 ridgeAt(double d, int layer) { return section(d, layer).point(.012); }

    private record Fold(Vec3 axisPoint, Vec3 radial, Vec3 around, double r, double sign, double alpha, double glint) {
        Vec3 point(double lip) {
            // A chordal fold with two faces and a raised ridge; the edge tapers into windward air.
            double crease = Math.max(0, 1 - Math.abs(lip + .015));
            return axisPoint.add(radial.scale(r*(.88 + .18*lip + .14*crease)))
                    .add(around.scale(r*sign*(.23*lip + .07*crease)));
        }
    }

    void draw(VertexConsumer out, boolean textured, double strength) {
        double tail = start(), reach = front - tail, power = duration() * strength;
        if (reach <= .15 || power < .008) return;
        int steps = Math.clamp((int)Math.ceil(reach/.83), 3, 64);
        boolean backToFront = -origin.dot(axis) < (tail + front)*.5;
        // Outermost folds before the inner hot ridges; near axial stations overlay distant ones.
        for (int layer = 0; layer < RADIUS.length; layer++) {
            double d = backToFront ? front : tail;
            Fold a = section(d, layer);
            Vec3[] prev = new Vec3[LIP.length], next = new Vec3[LIP.length];
            for (int j = 0; j < LIP.length; j++) prev[j] = a.point(LIP[j]);
            for (int i = 1; i <= steps; i++) {
                double t = (double)i/steps;
                double e = tail + reach*(backToFront ? 1-t : t);
                Fold b = section(e, layer);
                for (int j = 0; j < LIP.length; j++) next[j] = b.point(LIP[j]);
                if (a.alpha+b.alpha > .018) {
                    for (int j = 0; j < LIP.length-1; j++) {
                        emit(out, prev[j], d, a, j, layer, power, textured);
                        emit(out, next[j], e, b, j, layer, power, textured);
                        emit(out, next[j+1], e, b, j+1, layer, power, textured);
                        emit(out, prev[j+1], d, a, j+1, layer, power, textured);
                    }
                }
                Vec3[] swap = prev; prev = next; next = swap;
                a = b; d = e;
            }
        }
    }

    private void emit(VertexConsumer out, Vec3 p, double d, Fold fold, int j, int layer, double power, boolean textured) {
        var vertex = out.addVertex((float)p.x,(float)p.y,(float)p.z);
        if (textured) vertex.setUv((float)(.31*d - .91*age + layer*3.4 + seed*.11), (float)(.5+.5*LIP[j]));
        int rgb = j == 3 && fold.glint < .58 ? 0xfe705b : COLORS[j];
        double alpha = power * fold.alpha * OPACITY[j] * smooth((p.length()-.65)/1.55);
        vertex.setColor(rgb | (int)(255*Math.clamp(alpha,0,1)) << 24);
    }

    void crests(VertexConsumer out, double strength) {
        double tail = start(), reach = front-tail, power = strength*duration();
        if (reach <= .15 || power < .008) return;
        // The axial discharge is thin. Its two shearing filaments leave the silhouette of a struck entity readable.
        // A moving caster can already be below the original muzzle. Only the bright leading portion
        // persists in world space; the hand pass joins the real blade to the axis during discharge.
        double spineTail = Math.max(tail, Math.max(2.65, EaRift.front(age - 4.75,power)));
        double spineReach = front - spineTail;
        int coreSteps = Math.max(1, (int)Math.ceil(spineReach / .86));
        for (int strand = 0; strand < 2 && spineReach > .1; strand++) {
            Vec3 prev = spine(spineTail,strand);
            for (int i = 1; i <= coreSteps; i++) {
                double d = spineTail+spineReach*i/coreSteps;
                Vec3 next = spine(d,strand);
                double force = power * (.23+.77*(1-smooth((localAge(d)-5)/9))) * smooth((d-spineTail)/1.35);
                double r = .013 + .033*(1-Math.exp(-d/12));
                stroke(out,prev,next,r*2.7,r*2.7,0xdc3140,.55*force);
                stroke(out,prev,next,r,r,0xffdeb7,force);
                prev=next;
            }
        }
        for (int layer = 0; layer < RADIUS.length; layer++) {
            // A staggered set of shorter fibers is swept off each active bank. Their ends lead in depth.
            int strokes = layer == 0 ? 11 : 8;
            for (int i = 0; i < strokes; i++) {
                double cycle = i*.61803399 + age*(.061+.007*(i%3)) + layer*.32 + seed*.019;
                double u = cycle-Math.floor(cycle);
                double d = tail+reach*(.07+.87*u);
                double run = Math.min(front-d, .35 + .095*d + .28*(i%3));
                double lip = i%2 == 0 ? 1.09+.14*(i%4) : -.91-.10*(i%3);
                Fold a = section(d,layer), b = section(d+run*.48,layer), c=section(d+run,layer);
                double strengthHere = power * (.085+.915*a.alpha) * Math.sin(Math.PI*u);
                double w = Math.min(.049, .0036*d);
                Vec3 heel=a.point(lip), mid=b.point(lip), tip=c.point(lip+.045);
                int tint = i%4==0 ? 0xffebcb : 0xfe6054;
                stroke(out,heel,mid,0,w,tint,strengthHere);
                stroke(out,mid,tip,w,w*.13,tint,strengthHere);
            }
        }
    }

    private Vec3 spine(double d, int strand) {
        double angle = (strand == 0 ? .17 : -.13)*d + (strand == 0 ? -.25 : .21)*age + strand*2.6;
        double radius = Math.min(.32, .017*d) * (.20+.80*Math.abs(Math.sin(.16*d-.12*age+strand)))
                * smooth((front-d)/2.6);
        return origin.add(axis.scale(d)).add(right.scale(radius*Math.cos(angle))).add(up.scale(radius*Math.sin(angle)));
    }

    private void stroke(VertexConsumer out, Vec3 a, Vec3 b, double wa, double wb, int rgb, double opacity) {
        Vec3 across = b.subtract(a).cross(a);
        across = across.lengthSqr()<1e-9 ? right : across.normalize();
        Vec3 sa = across.scale(wa), sb=across.scale(wb);
        int alphaA = (int)(255*Math.clamp(opacity*smooth((a.length()-.90)/1.75),0,1));
        int alphaB = (int)(255*Math.clamp(opacity*smooth((b.length()-.90)/1.75),0,1));
        solid(out,a.subtract(sa),rgb | alphaA<<24); solid(out,b.subtract(sb),rgb | alphaB<<24);
        solid(out,b.add(sb),rgb | alphaB<<24); solid(out,a.add(sa),rgb | alphaA<<24);
    }

    private static void solid(VertexConsumer out, Vec3 p, int color) {
        out.addVertex((float)p.x,(float)p.y,(float)p.z).setColor(color);
    }

    private static double smooth(double v) {
        double t = Math.clamp(v, 0, 1);
        return t*t*(3-2*t);
    }
    private static double bell(double v) { return Math.exp(-v*v); }
}
