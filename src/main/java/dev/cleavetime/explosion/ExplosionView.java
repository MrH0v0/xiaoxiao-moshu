package dev.cleavetime.explosion;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** Render-camera offsets only. The target and the player's rotation stay in world space. */
public record ExplosionView(double lift, double zoom, double pitch, double yaw, double roll) {
    public static final ExplosionView STILL = new ExplosionView(0,1,0,0,0);

    private static double ramp(double t, double first, double last) {
        return ExplosionScene.ease((t-first)/(last-first));
    }
    private static double pulse(double t, double a, double b, double c, double d) {
        return ramp(t,a,b)*(1-ramp(t,c,d));
    }
    /** Projection, release and the later recoil use one clock. */
    public record Arms(double lift,double drive,double brace,double material) {
        public static final Arms REST=new Arms(0,0,0,0);
        public Vec3 grip(int hand) {
            return new Vec3(hand*(.45-.20*lift-.15*drive+.11*brace),
                    -.46+.06*lift+.26*brace,-.86-.20*drive+.10*brace);
        }
        // Match the projected relic's actual orb through the hand and world cameras.
        public Vec3 glow(Vec3 tip,Vec3 eye,Matrix4fc clipToWorld,double aspect) {
            double extent=-tip.z*Math.tan(Math.toRadians(35));
            var ray=clipToWorld.transformProject((float)(tip.x/(extent*aspect)),(float)(tip.y/extent),.93f,new Vector3f());
            return eye.add(new Vec3(ray.x,ray.y,ray.z).normalize().scale(1.24+.32*drive));
        }
    }
    public static Arms arms(ExplosionCast cast, Vec3 eye, double now) {
        if (cast==null) return Arms.REST;
        double t=now-cast.changed();
        if (cast.stage()!=ExplosionCast.Stage.RELEASE) {
            boolean cancel=cast.stage()==ExplosionCast.Stage.CANCEL;
            double material=Math.clamp(1+((cancel?cast.changed():now)-cast.opened())/ExplosionCast.PROJECTION,0,1);
            double hold=cancel ? 1-ramp(t,0,ExplosionCast.CANCEL_TAIL) : 1;
            return new Arms(ExplosionScene.ease(material*1.68)*hold,0,0,material>=1 ? 1 : material*hold);
        }
        double arrival=cast.waveAge(eye,now);
        return new Arms(1-ramp(t,0,21),pulse(t,0,2.3,5,21),pulse(arrival,-3.1,1.4,4,19),1);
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
        double arrival=cast.waveAge(eye,now);
        // Keep the focal length fixed while the blast grows. Follow the rising mass only
        // after it has left a readable silhouette against the ground.
        double far=ramp(distance,25,80);
        double close=1-ramp(distance,10,42);
        double height=ExplosionScene.focusHeight(t)+ (15+5*far)*ramp(fire,2,38)
                +(12+23*far)*ramp(fire,39,133);
        double base=Math.atan2(aim.y,aim.horizontalDistance());
        double lift=Math.toDegrees(Math.atan2(aim.y+height,aim.horizontalDistance())-base);
        double limit=39-12*close+close*22*pulse(t,0,25,45,63);
        lift=Math.min(limit,lift)*framing*ramp(aim.horizontalDistance(),.1,3)*(1-ramp(fire,187,249));
        double push=ramp(t,12,44)*(1-ramp(fire,32,90));
        double zoom=1+framing*(.085*pulse(t,0,3,6,18)-.17*far*push
                +(.13+.11*close)*(1-far)*ramp(t,7,27)*(1-ramp(fire,104,192))
                +.18*far*pulse(fire,34,99,191,249));

        // The flash is immediate. The larger jolt arrives with the visible front at the observer.
        double throwBack=pulse(t,0,2,2,10);
        double flash=pulse(fire,-.7,.7,1,5);
        double wave=pulse(arrival,-.6,1,1.45,6.4);
        double rebound=pulse(arrival,3.5,6.5,7,14);
        double flutter=pulse(arrival,0,1.6,4,25);
        double kick=-2.9*throwBack-1.3*flash-(4.85+.62*close)*wave+1.5*rebound
                +flutter*(.82*Math.sin(arrival*1.18)+.37*Math.cos(arrival*2.13));
        double sway=-1.18*wave+flutter*.54*Math.sin(arrival*.79);
        double roll=3.9*throwBack+1.25*flash-3.8*wave+1.3*rebound+.86*flutter*Math.cos(arrival*.81);
        return new ExplosionView(lift,zoom,kick,sway,roll);
    }
}
