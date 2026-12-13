package dev.cleavetime.client;

import dev.cleavetime.sword.SwordForm;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Aim and the leading bevel stay in one vertical plane. Both hands follow this single rigid pose. */
final class SwordStance {
    private static final Vec3 UP = new Vec3(0, 1, 0), FORWARD = new Vec3(0, 0, 1);
    private SwordStance() {}

    static SwordRelic.Pose fromItemMatrix(Matrix4f matrix, boolean eyes, double aspect) {
        // The native grip lies on the 16px icon diagonal, three pixels in from its lower corner.
        Vec3 hand = new Vec3(matrix.transformPosition(new Vector3f(-.3125F, -.3125F, 0)));
        Vec3 axis = new Vec3(matrix.transformDirection(new Vector3f(1, 1, 0))).normalize();
        Vec3 cross = new Vec3(matrix.transformDirection(new Vector3f(1, -1, 0))).normalize();
        // Match the original close first-person grip. On narrower screens
        // pull the wrist inward so the sword does not leave the frame entirely.
        if(eyes)hand=hand.scale(1.16).multiply(Math.min(1,aspect*9/16),1,1);
        return new SwordRelic.Pose(hand.subtract(axis.scale(SwordRelic.Pose.UPPER)),axis,cross);
    }

    // Sweep in the lower half of the frame. Give a narrow viewport more depth
    // without shortening the sword or changing the equipped item transform.
    static SwordRelic.Pose projectionBase(Matrix4f hand, HumanoidArm arm, double aspect, double t) {
        int sign=arm==HumanoidArm.RIGHT?1:-1;
        double distance=Math.max(.94,(16./9)/aspect);
        double reach=1-SwordProjection.enter(t);
        double pull=SwordProjection.viewGripX(t)+.08*reach;
        var grip=new Vec3(hand.transformPosition(new Vector3f((float)(sign*(pull-.56)),
                (float)(.52-(.211+.235*reach)*distance),(float)(.72-.89*distance))));
        return new SwordRelic.Pose(grip,new Vec3(-sign,.086,.252),new Vec3(0,-.565,-.825));
    }

    // Receive the blade upright before easing into the shared charge pose. At contact
    // the world animation alone would point the tip almost directly down the view ray.
    static SwordRelic.Pose receive(SwordRelic.Pose world,Vec3 eye,Vec3 right,Vec3 up,Vec3 forward,
                                   double phase,double fovRatio) {
        double t=RitualFrame.smooth(phase);
        // Preserve the projected length when switching from the 70 degree hand pass to the world FOV.
        double contact=69+Math.clamp(20*(fovRatio-1),0,15);
        double a=Math.toRadians(contact+(90-contact)*t);
        Vec3 grip=eye.add(right.scale(.218*world.units())).add(up.scale(-.272*world.units()))
                .add(forward.scale(.665*world.units()));
        Vec3 axis=up.scale(Math.sin(a)).add(forward.scale(Math.cos(a)));
        Vec3 edge=forward.scale(Math.sin(a)).subtract(up.scale(Math.cos(a)));
        return new SwordRelic.Pose(grip,axis,edge,world.units()).blend(world,t);
    }

    // Width available either side of the reticle before the nearer guard wing.
    static int hintMargin(int width,int height) {
        return Math.min(width/4,height*4/9);
    }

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
