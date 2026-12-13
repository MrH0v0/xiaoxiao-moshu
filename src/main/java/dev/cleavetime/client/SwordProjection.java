package dev.cleavetime.client;

import net.minecraft.world.phys.Vec3;

/** The same moving contact drives the two wrists, the mesh and its leading glint. */
final class SwordProjection {
    private SwordProjection() {}

    static final double HILT=-.032;
    private static final double TOUCH=.20, TIP=.83;
    private static final double START=.23, RANGE=.66, LENGTH=1.4;

    static double enter(double t) { return RitualFrame.smooth(t/TOUCH); }
    private static double draw(double t) { return RitualFrame.smooth((t-TOUCH)/(TIP-TOUCH)); }
    private static double leave(double t) { return RitualFrame.smooth((t-TIP)/(1-TIP)); }

    // Form the hilt while the hands meet. Reserve the last part of the existing
    // projection for the tip settling and the tracing hand dropping clear.
    static double material(double t) {
        return .306*enter(t)+.590*draw(t)+.104*leave(t);
    }

    static double deposit(double distance) { return START+RANGE*Math.clamp(distance/LENGTH,0,1); }
    static double front(double progress) {
        return Math.min(SwordRelic.Pose.bladeLengthAt(12),.095+Math.max(0,progress-START)*LENGTH/RANGE);
    }

    private static double along(double t) { return Math.max(.238,front(material(t))); }

    // Both cameras use the same opening of the two hands. The eye pass
    // starts a little to the dominant side so the first spark clears the reticle.
    private static double halfSpan(double t) { return (along(t)-HILT)*.5; }

    static double viewGripX(double t) {
        // Drive the entire offset from the clamped seam. Once the tip is solid
        // the main fist holds still while the last sparks finish settling.
        return .13+.925*halfSpan(t);
    }

    static Vec3 trace(SwordRelic.Pose sword,Vec3 rest,double t,int side) {
        var contact=sword.grip().add(sword.axis().scale(along(t)*sword.units())).add(0,-.138,.012);
        double away=leave(t);
        var returnPath=contact.lerp(new Vec3(.26*side,-.456,-.72),away).add(0,-.24*away*(1-away),0);
        return rest.lerp(returnPath,enter(t));
    }

    // Model space has Y down. Share the reach between two rigid arms. As the
    // hands spread, the wrists describe arcs of constant radius about the shoulders.
    static SwordRelic.Pose body(double dominant,double t) {
        double half=halfSpan(t), lateral=half-.3125;
        double reach=Math.sqrt(.5625*.5625-lateral*lateral);
        return new SwordRelic.Pose(new Vec3(dominant*(half+HILT),.125+.5*reach,-.8660254*reach),
                new Vec3(-dominant,0,0),new Vec3(0,.62,-.785));
    }

    static Vec3 mainWrist(SwordRelic.Pose sword) {
        return sword.grip().add(sword.axis().scale(HILT*sword.units()));
    }

    static Vec3 supportWrist(SwordRelic.Pose horizontal,double t) {
        double away=leave(t);
        return horizontal.grip().add(horizontal.axis().scale(along(t)-.26*away))
                .add(0,.075+.25*away,0);
    }

    static void trail(HandLight light,SwordRelic.Pose pose,double progress,int color) {
        double y=front(progress);
        double alpha=RitualFrame.smooth((y-.24)/.16)*(1-RitualFrame.smooth((progress-.88)/.10));
        if(alpha<.001)return;
        double scale=pose.units();
        var edge=pose.grip().add(pose.axis().scale(y*scale)).add(pose.cross().scale(-.051*scale));
        var tail=edge.subtract(pose.axis().scale(Math.min(.36,y-.20)*scale));
        light.stroke(tail,edge,0,.013*scale,color,.85*alpha);
        light.stroke(edge,edge.add(pose.cross().scale(.113*scale)),.012*scale,.004*scale,color,alpha);
    }
}
