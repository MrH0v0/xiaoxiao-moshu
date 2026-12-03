package dev.cleavetime.explosion;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** Render-camera offsets only. The target and the player's rotation stay in world space. */
public record ExplosionView(double lift, double zoom, double pitch, double yaw, double roll) {
    public static final ExplosionView STILL = new ExplosionView(0,1,0,0,0);
    public static final double WAVE_SPEED = 3.4; // blocks per tick

    private static double ramp(double t, double first, double last) {
        return ExplosionScene.ease((t-first)/(last-first));
    }
    private static double pulse(double t, double a, double b, double c, double d) {
        return ramp(t,a,b)*(1-ramp(t,c,d));
    }
    /** Staff arm before bob and equip animations, mirrored for left-handed players. */
    public record Arms(double lift,double drive,double brace) {
        public static final Arms REST=new Arms(0,0,0);
        public Vec3 grip(int hand) {
            return new Vec3(hand*(.54-.22*lift-.42*drive+.025*brace),
                    -.51+.15*lift+.32*drive+.26*brace,-.81-.18*drive+.10*brace);
        }
        public Vec3 elbow(int hand) { return new Vec3(hand*.64,-.60,-.40); }
        public double tilt() { return -57*drive-7*brace; }
        public double sweep() { return 12+23*lift+44*drive-14*brace; }
        // The item and the world use separate projections. Put the glow along the
        // world ray behind the cyan gem (25,7 in the 32px staff sprite).
        public Vec3 glow(int hand,Vec3 eye,Matrix4fc clipToWorld,double aspect) {
            double s=Math.toRadians(sweep()), a=Math.toRadians(tilt());
            double offset=(25./32-.5+.27)*.78;
            double vertical=offset*(Math.cos(s)+Math.sin(s));
            var tip=grip(hand).add(hand*offset*(Math.cos(s)-Math.sin(s)),
                    vertical*Math.cos(a),vertical*Math.sin(a));
            double extent=-tip.z*Math.tan(Math.toRadians(35));
            var ray=clipToWorld.transformProject((float)(tip.x/(extent*aspect)),(float)(tip.y/extent),.93f,new Vector3f());
            return eye.add(new Vec3(ray.x,ray.y,ray.z).normalize().scale(1.24+.32*drive));
        }
    }
    public static Arms arms(ExplosionCast cast, Vec3 eye, double now) {
        if (cast==null) return Arms.REST;
        double t=now-cast.changed();
        if (cast.stage()!=ExplosionCast.Stage.RELEASE) {
            double hold=cast.stage()==ExplosionCast.Stage.CANCEL ? 1-ramp(t,0,ExplosionCast.CANCEL_TAIL) : 1;
            return new Arms(ramp(now-cast.opened(),0,58)*hold,0,0);
        }
        double thrust=ramp(t,0,2.7);
        double arrival=t-ExplosionCast.IMPACT-eye.distanceTo(cast.target())/WAVE_SPEED;
        return new Arms(1-thrust,thrust*(1-ramp(t,5,19)),pulse(arrival,-3.1,1.4,4,19));
    }
    public static ExplosionView sample(ExplosionCast cast, Vec3 eye, Vec3 gaze, double now) {
        Vec3 aim=cast.target().subtract(eye);
        double distance=aim.length();
        double framing=ramp(aim.normalize().dot(gaze),.86,.994);
        if (cast.stage()!=ExplosionCast.Stage.RELEASE) {
            double age=(cast.stage()==ExplosionCast.Stage.CHANT?now:cast.changed())-cast.opened();
            double hold=cast.stage()==ExplosionCast.Stage.CANCEL
                    ? 1-ramp(now-cast.changed(),0,ExplosionCast.CANCEL_TAIL) : 1;
            double look=pulse(age,21,75,96,147)*framing*hold;
            return new ExplosionView(28*look,1+.13*look,0,0,-2.1*look);
        }
        double t=now-cast.changed();
        double fire=t-ExplosionCast.IMPACT;
        double arrival=fire-distance/WAVE_SPEED;
        // Follow the path from the hand to the upper ring, then down to the point of ignition.
        double height=12*ramp(t,5,28)+17*pulse(t,14,35,41,62)
                +17*ramp(fire,5,36)+29*ramp(fire,54,127);
        double base=Math.atan2(aim.y,aim.horizontalDistance());
        double lift=Math.toDegrees(Math.atan2(aim.y+height,aim.horizontalDistance())-base);
        lift=Math.min(39,lift)*framing*(1-ramp(fire,174,242));
        double far=ramp(distance,25,80);
        double push=pulse(t,11,46,ExplosionCast.IMPACT+5,ExplosionCast.IMPACT+19);
        double zoom=1+framing*(.115*pulse(t,0,3,6,18)
                -far*(.39*push+.17*pulse(t,56,66,ExplosionCast.IMPACT+4,ExplosionCast.IMPACT+10))
                +.17*pulse(fire,26,76,164,240));

        // The flash is immediate. The larger jolt arrives with the visible front at the observer.
        double throwBack=pulse(t,0,2,2,10);
        double flash=pulse(fire,-.7,.7,1,5);
        double wave=pulse(arrival,-1.5,1.2,1.2,9);
        double flutter=pulse(arrival,-.4,2,6,38);
        double kick=-2.9*throwBack-1.7*flash-4.8*wave
                +flutter*(1.12*Math.sin(arrival*.92)+.48*Math.cos(arrival*1.93));
        double sway=-1.05*wave+flutter*.78*Math.sin(arrival*.76);
        double roll=4.3*throwBack+1.35*flash-3.4*wave+1.06*flutter*Math.cos(arrival*.81);
        return new ExplosionView(lift,zoom+.21*wave,kick,sway,roll);
    }
}
