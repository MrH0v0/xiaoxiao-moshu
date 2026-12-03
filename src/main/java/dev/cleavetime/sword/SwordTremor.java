package dev.cleavetime.sword;

import net.minecraft.world.phys.Vec3;

/** Angular displacement only, evaluated on the same fractional clock as the landing volume. */
public final class SwordTremor {
    private SwordTremor() {}

    public static double radius(SwordBeam beam) { return 128 + beam.blastRadius(); }

    private static double ease(double x) {
        x = Math.clamp(x, 0, 1);
        return x*x*(3-2*x);
    }

    /** Pitch, yaw and roll in degrees. No state to restart on a packet correction or camera switch. */
    public static Vec3 angles(SwordBeam beam, double age, Vec3 eye, double yaw) {
        if (beam.landfall() == null) return Vec3.ZERO;
        boolean dark = beam.form() == SwordForm.MORGAN;
        double after = SwordForm.energyBeat(age - beam.form().impactTick)
                - beam.origin().distanceTo(beam.end()) / beam.form().blocksPerBeat;
        // goldenLanding's pilot and blackLanding's first red jet. The constrained core is quiet.
        double start = dark ? 10.18 : .04, end = dark ? 32 : 25;
        if (after <= start || after >= end) return Vec3.ZERO;
        Vec3 source = beam.landfall().subtract(eye);
        double r = source.length() / radius(beam);
        if (r >= 1) return Vec3.ZERO;
        double t = (after-start)*SwordForm.ENERGY_STRETCH/20.;
        double envelope = (.60*Math.exp(-3.85*t)+.40*Math.exp(-.59*t)) *
                (1-ease((after-end+7)/7));
        double gain = (1-ease(r)) * envelope * (1+.14*(1-1/beam.heightScale()));
        double az = Math.toRadians(yaw);
        double flank = (source.x*Math.cos(az)+source.z*Math.sin(az))
                / Math.sqrt(4+source.horizontalDistanceSqr());
        // One hard lift, a recoil, then two out-of-phase, slowing oscillations.
        double phase = (dark ? 17.6 : 15.2)*t + (dark ? 3.75 : 3.15)*(1-Math.exp(-4.6*t));
        double lift = .80*Math.sin(phase)+.20*Math.sin(1.58*phase);
        double shear = .67*Math.sin(.83*phase)+.33*Math.sin(1.87*phase);
        double pitch = -(dark ? 4.05 : 3.27)*lift*(1-.23*flank*flank);
        double pan = (dark ? 1.17 : .48)*shear + (dark ? 1.38 : 1.08)*flank*lift;
        double roll = (dark ? .91 : .42)*Math.sin(.58*phase)-.58*flank*shear;
        return new Vec3(pitch*gain, pan*gain, roll*gain);
    }

    /** Several simultaneous eruptions cannot multiply camera travel without limit. */
    public static Vec3 limit(Vec3 sum, double preference) {
        double full = Math.max(1, Math.max(Math.abs(sum.x)/3.75,
                Math.max(Math.abs(sum.y)/2.05, Math.abs(sum.z)/1.22)));
        return sum.scale(Math.clamp(preference, 0., 1.) / full);
    }
}
