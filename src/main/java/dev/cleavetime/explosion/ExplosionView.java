package dev.cleavetime.explosion;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** Camera and hand poses only. The target and the player's rotation stay in world space. */
public record ExplosionView(double lift, double zoom, double pitch, double yaw, double roll) {
    public static final ExplosionView STILL = new ExplosionView(0,1,0,0,0);

    private static double ramp(double t, double first, double last) {
        return ExplosionScene.ease((t-first)/(last-first));
    }
    private static double pulse(double t, double a, double b, double c, double d) {
        return ramp(t,a,b)*(1-ramp(t,c,d));
    }
    /** Chronology shared by the wrist, the illuminated carving and the floating ruby. */
    public record Resonance(double age,double power,double cycles,double spin,double orbit,double flash,double tilt) {
        public static final Resonance IDLE=new Resonance(0,0,0,0,0,0,0);
        public double heat(double height) {
            double start=78*(height+.11);
            return power*ramp(age,start,start+10);
        }
        public double beat(double height) {
            double phase=cycles-.84*height;
            return 1-ExplosionScene.ease(Math.abs(phase-Math.rint(phase))*3.2);
        }
    }
    private static Resonance resonance(ExplosionCast cast,double now,double arrival) {
        boolean release=cast.stage()==ExplosionCast.Stage.RELEASE;
        boolean cancel=cast.stage()==ExplosionCast.Stage.CANCEL;
        double t=now-cast.changed();
        // CHANT packets refresh changed every second. Only opened is a stable phase origin.
        double age=(cancel?cast.changed():now)-cast.opened();
        double hold=cancel?1-ramp(t,0,ExplosionCast.CANCEL_TAIL)
                :release?1-ramp(t,24,ExplosionScene.LINK_END):1;
        double echo=release?pulse(arrival,0,1.6,2.5,10):0;
        if(age<=0 || hold==0 && echo==0)return Resonance.IDLE;
        double cycles=age/35+Math.max(0,age-78)/43;
        double power=hold*(.52*ramp(age,0,18)+.23*ramp(age,35,89)+.25*ramp(age,122,ExplosionCast.CHARGE));
        double spin=ramp(age,35,ExplosionCast.CHARGE);
        if(cancel)spin+=(Math.rint(spin)-spin)*(1-hold);
        double orbit=power*ramp(age,35,89)*(release?1-ramp(t,0,3):1);
        double flash=release?pulse(t,0,1.7,3,12)+.56*echo:0;
        // The shaft rocks about the fist. The later kick follows the front, not ignition.
        double tilt=power*(.032+.011*Math.sin(cycles*2*Math.PI));
        if(release)tilt+=.070*pulse(t,0,2,2,5)-.031*pulse(t,3,6,6,11)+.034*echo;
        return new Resonance(age,power,cycles,spin*2*Math.PI,orbit,flash,tilt);
    }
    /** The wrist stays on the same section of the binding from projection through recoil. */
    public record Arms(double lift,double drive,double brace,double material,Resonance resonance) {
        public static final Arms REST=new Arms(0,0,0,0,Resonance.IDLE);
        public Arms solid() { return material==1?this:new Arms(lift,drive,brace,1,resonance); }
        public Vec3 grip(int hand) {
            return new Vec3(hand*(.78-.062*lift-.025*drive+.059*brace),
                    -.65+.15*lift-.020*drive+.19*brace,-1.065-.015*lift-.045*drive+.05*brace);
        }
        /** Pitch about the fist, keeping the hook in the forward plane of both cameras. */
        public Vec3 shaft(int hand) {
            double tilt=resonance.tilt();
            Vec3 raised=new Vec3(hand*(.085-.17*lift-.153*drive+.073*brace+.35*tilt),
                    .96,-.22-.097*drive-.10*brace+tilt);
            return raised.xRot((float)Math.toRadians(53*drive)).normalize();
        }
        // Match the projected relic's actual orb through the hand and world cameras.
        public Vec3 glow(Vec3 tip,Vec3 eye,Matrix4fc clipToWorld,double aspect) {
            double extent=-tip.z*Math.tan(Math.toRadians(35));
            var ray=clipToWorld.transformProject((float)(tip.x/(extent*aspect)),(float)(tip.y/extent),.93f,new Vector3f());
            return eye.add(new Vec3(ray.x,ray.y,ray.z).normalize().scale(tip.length()));
        }
    }
    public static Arms arms(ExplosionCast cast, Vec3 eye, double now) {
        if (cast==null) return Arms.REST;
        double t=now-cast.changed();
        if (cast.stage()!=ExplosionCast.Stage.RELEASE) {
            boolean cancel=cast.stage()==ExplosionCast.Stage.CANCEL;
            double material=Math.clamp(1+((cancel?cast.changed():now)-cast.opened())/ExplosionCast.PROJECTION,0,1);
            double hold=cancel ? 1-ramp(t,0,ExplosionCast.CANCEL_TAIL) : 1;
            return new Arms(ExplosionScene.ease(material*1.68)*hold,0,0,material>=1 ? 1 : material*hold,resonance(cast,now,0));
        }
        double arrival=cast.waveAge(eye,now);
        return new Arms(1-ramp(t,44,64),pulse(t,0,4.5,ExplosionScene.LINK_END,61),pulse(arrival,-3.1,1.4,4,19),1,resonance(cast,now,arrival));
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
        double flat=aim.horizontalDistance();
        double base=Math.atan2(aim.y,flat);
        double spark=aim.y+ExplosionScene.SPARK_HEIGHT;
        double lift;
        if (fire<0) {
            // Ease between viewing angles. Following a linearly rising point at close
            // range would whip the camera past the horizon and stop it abruptly.
            double low=Math.min(39-12*close,Math.toDegrees(Math.atan2(spark,flat)-base));
            double high=Math.min(39+16*close,Math.toDegrees(Math.atan2(spark+17,flat)-base));
            lift=low*ramp(t,1,17)+(high-low)*pulse(t,5,25,45,62);
        } else {
            double height=spark+(15+5*far)*ramp(fire,2,38)+(12+23*far)*ramp(fire,39,133);
            lift=Math.min(39-12*close,Math.toDegrees(Math.atan2(height,flat)-base));
        }
        lift*=framing*ramp(flat,.1,3)*(1-ramp(fire,187,249));
        double push=ramp(t,12,44)*(1-ramp(fire,32,90));
        double zoom=1+framing*(-.17*far*push
                +(.13+.11*close)*(1-far)*ramp(t,7,27)*(1-ramp(fire,104,192))
                +.18*far*pulse(fire,34,99,191,249));

        // The flash is immediate. The larger jolt arrives with the visible front at the observer.
        double flash=pulse(fire,-.7,.7,1,5);
        double wave=pulse(arrival,-.6,1,1.45,6.4);
        double rebound=pulse(arrival,3.5,6.5,7,14);
        double flutter=pulse(arrival,0,1.6,4,25);
        double kick=-1.3*flash-(4.85+.62*close)*wave+1.5*rebound
                +flutter*(.82*Math.sin(arrival*1.18)+.37*Math.cos(arrival*2.13));
        double sway=-1.18*wave+flutter*.54*Math.sin(arrival*.79);
        double roll=1.25*flash-3.8*wave+1.3*rebound+.86*flutter*Math.cos(arrival*.81);
        return new ExplosionView(lift,zoom,kick,sway,roll);
    }
}
