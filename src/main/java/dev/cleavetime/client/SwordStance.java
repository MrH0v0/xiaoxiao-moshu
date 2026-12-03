package dev.cleavetime.client;

import dev.cleavetime.sword.SwordForm;
import net.minecraft.world.phys.Vec3;

/** Aim and the leading bevel stay in one vertical plane. Both hands follow this single rigid pose. */
final class SwordStance {
    private static final Vec3 UP = new Vec3(0, 1, 0), FORWARD = new Vec3(0, 0, 1);
    private SwordStance() {}

    static Vec3 bodyGrip(SwordMotion.Frame f) {
        return new Vec3(f.gripX(),f.gripY(),f.gripZ());
    }

    /** Relative to the eye, with positive Z into the scene. Camera pitch can never pull the hilt away. */
    static Vec3 viewGrip(Vec3 body, SwordForm form, double release) {
        double lift=RitualFrame.smooth((body.y-.92)/.96);
        Vec3 rest=new Vec3(.15+.46*body.x,-.37+.16*lift,.49+.205*Math.clamp(body.z/.86,0,1));
        if(release<0)return rest;
        // The hand near the brow leads the fast part of the cut. Carry the compression
        // through the impact even with camera recoil and the exposure pass disabled.
        double t=release-form.impactTick;
        double brace=RitualFrame.smooth(release/2.8)*(1-RitualFrame.smooth((t+2.7)/2.65));
        double drive=RitualFrame.smooth((t+2.8)/2.8)*(1-RitualFrame.smooth((t-6)/10));
        double press=RitualFrame.smooth((t+.32)/1.25)*(1-RitualFrame.smooth((t-3.4)/6.3));
        // Ease off the centreline after the brake so the foreshortened
        // metal clears the fists and frames the impact in the distance.
        double recover=RitualFrame.smooth((t-2.9)/7.1)*(1-RitualFrame.smooth((t-13)/12));
        return rest.add(.037*brace-.088*drive+.139*recover,
                .19*brace-.044*press-.023*recover,-.087*brace+.067*drive-.059*recover);
    }

    static SwordRelic.Pose pose(SwordMotion.Frame frame,Vec3 grip, Vec3 target, boolean committed) {
        Vec3 delta = target.subtract(grip);
        Vec3 heading = new Vec3(delta.x, 0, delta.z);
        double horizontal = heading.length();
        heading = horizontal < 1e-6 ? FORWARD : heading.scale(1 / horizontal);
        double elevation = Math.toDegrees(Math.atan2(delta.y, horizontal));
        double angle = frame.angle();
        // Raised means world vertical even when the reticle points uphill. Impact meets the locked ray.
        if (committed) angle += elevation * Math.clamp(1 - frame.angle() / 90, 0, 1);
        double rad = Math.toRadians(angle);
        Vec3 axis = UP.scale(Math.sin(rad)).add(heading.scale(Math.cos(rad)));
        Vec3 edge = heading.scale(Math.sin(rad)).subtract(UP.scale(Math.cos(rad)));
        return new SwordRelic.Pose(grip, axis, edge);
    }
}
