package dev.cleavetime.client;

import dev.cleavetime.sword.SwordForm;
import net.minecraft.world.phys.Vec3;

/** Aim and the leading bevel stay in one vertical plane. Both hands follow this single rigid pose. */
final class SwordStance {
    private static final Vec3 UP = new Vec3(0, 1, 0), FORWARD = new Vec3(0, 0, 1);
    private SwordStance() {}

    static Vec3 bodyGrip(SwordForm form,SwordMotion.Frame f,double release) {
        Vec3 keyed=new Vec3(f.gripX(),f.gripY(),f.gripZ());
        if(release<0)return keyed;
        boolean dark=form==SwordForm.MORGAN;
        double drop=RitualFrame.smooth(1-Math.max(0,f.angle())/90)
                *(1-RitualFrame.smooth((release-(dark?22:19))/(dark?16:12)));
        // With the original upright player model the upper grip crosses the sternum.
        Vec3 chest=new Vec3(f.gripX(),dark?1.205:1.235,dark?.48:.50);
        double t=release-form.impactTick;
        double brace=RitualFrame.smooth(release/2.2)*(1-RitualFrame.smooth((t+3.8)/3.1));
        double follow=RitualFrame.smooth(t/1.8)*(1-RitualFrame.smooth((t-1.8)/4.3));
        return keyed.lerp(chest,drop).add(0,.075*brace-.072*follow,-.11*brace+.068*follow);
    }

    /** Relative to the eye, with positive Z into the scene. Camera pitch can never pull the hilt away. */
    static Vec3 viewGrip(Vec3 body, SwordForm form, double release) {
        double lift=RitualFrame.smooth((body.y-.92)/.96);
        Vec3 rest=new Vec3(.15+.46*body.x,-.37+.16*lift,.49+.205*Math.clamp(body.z/.86,0,1));
        if(release<0)return rest;
        // Pull the joined hands towards the eye, then drive both down and slightly forward.
        double t=release-form.impactTick;
        double brace=RitualFrame.smooth(release/2.)*(1-RitualFrame.smooth((t+3.6)/3.15));
        double drive=RitualFrame.smooth((t+3.4)/3.75)*(1-RitualFrame.smooth((t-.5)/6.2));
        return rest.add(.043*brace-.056*drive,.115*brace-.105*drive,-.095*brace+.064*drive);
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
