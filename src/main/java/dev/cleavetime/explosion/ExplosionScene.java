package dev.cleavetime.explosion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** World-space arrays and cel effects shared by the game and the offscreen preview. */
public final class ExplosionScene {
    public enum Kind { ARRAY, FLOW, CORE, WAVE, FIRE, CROSS, NEGATIVE, RAY, SKIRT, GROUND, EXPOSURE, ARC, IGNITION,
        CLOUD, FRAGMENTS, LENS }
    public static final int FRAGMENTS=320;
    public record Plane(Kind kind, Vec3 center, Vec3 across, Vec3 up, double clock, double progress, double seed, double alpha) {}
    private static final Vec3 UP = new Vec3(0,1,0);
    private static final double TURN = Math.PI*2;
    private static final double[] RADII = {12.45, 8.35, 4.8, 7.16, 9.7};
    private static final double[] HEIGHTS = {4.35, 7.5, 10.8, 14.9, 19.6};
    public static final double SPARK_HEIGHT=4;
    static double focusHeight(double t) {
        return SPARK_HEIGHT*ease((t-4)/20)+17*ease((t-9)/22)*(1-ease((t-43)/19));
    }
    private final Vec3 eye, feet, target, forward, right, palm;
    private final List<Plane> planes = new ArrayList<>(48);

    private ExplosionScene(ExplosionCast cast, Vec3 feet, Vec3 eye, Vec3 gaze, int hand, Vec3 glow,double now) {
        this.feet = feet; this.target = cast.target(); this.eye = eye;
        Vec3 aim = target.subtract(feet).multiply(1,0,1);
        if (aim.lengthSqr()<.001) aim = cast.forward().multiply(1,0,1);
        forward = aim.lengthSqr()<.001 ? new Vec3(0,0,-1) : aim.normalize();
        right = forward.cross(UP);
        Vec3 handRight=gaze.cross(UP);
        if (handRight.lengthSqr()<.001) handRight=right;
        Vec3 source=feet.add(0,1.86,0).add(gaze.scale(1.08)).add(handRight.normalize().scale(.55*hand));
        double detach=cast.stage()==ExplosionCast.Stage.RELEASE ? ease((now-cast.changed()-6)/12) : 0;
        palm=glow==null ? source : glow.lerp(source,detach);
    }
    public static List<Plane> collect(ExplosionCast cast, Vec3 feet, Vec3 eye, Vec3 gaze, int hand, double now) {
        return collect(cast,feet,eye,gaze,hand,now,null);
    }
    public static List<Plane> collect(ExplosionCast cast, Vec3 feet, Vec3 eye, Vec3 gaze, int hand, double now, Vec3 glow) {
        if (now<cast.opened() || cast.stage()==ExplosionCast.Stage.CANCEL && cast.changed()<cast.opened())
            return List.of();
        var scene = new ExplosionScene(cast, feet, eye, gaze, hand,glow,now);
        double age = Math.max(0,now-cast.opened());
        double change = Math.max(0,now-cast.changed());
        switch (cast.stage()) {
            case CHANT -> scene.array(age,1);
            case CANCEL -> scene.array(Math.max(0,cast.changed()-cast.opened()),1-ease(change/ExplosionCast.CANCEL_TAIL));
            case RELEASE -> {
                if (change < 21) scene.array(cast.changed()-cast.opened()+change,1-ease(change/21));
                if (change < ExplosionCast.POINT) scene.discharge(change);
                else scene.impact(change-ExplosionCast.POINT);
            }
        }
        scene.planes.sort(painterOrder(eye));
        return scene.planes;
    }
    public static Comparator<Plane> painterOrder(Vec3 eye) {
        return Comparator.comparingInt((Plane p)->switch (p.kind) {
                    case GROUND -> 0;
                    case CLOUD -> 1;
                    case FRAGMENTS -> 3;
                    default -> 2;
                })
                .thenComparing(Comparator.comparingDouble((Plane p)->{
                    double depth=p.center.distanceTo(eye);
                    if (p.kind==Kind.WAVE && p.seed==1) depth-=p.progress*p.across.length()*.48;
                    return depth;
                }).reversed());
    }
    private void plane(Kind kind, Vec3 c, Vec3 x, Vec3 y, double t, double p, double seed, double alpha) {
        if (alpha>.003 && x.lengthSqr()>.000001 && y.lengthSqr()>.000001)
            planes.add(new Plane(kind,c,x,y,t,p,seed,Math.min(1,alpha)));
    }
    private Vec3 cameraRight(Vec3 normal) {
        Vec3 result = UP.cross(normal);
        return result.lengthSqr()<.00001 ? right : result.normalize();
    }
    private void cel(Kind kind, Vec3 c, double w, double h, double t, double p, double seed, double alpha) {
        Vec3 normal = eye.subtract(c).normalize();
        Vec3 x = cameraRight(normal), y = normal.cross(x);
        plane(kind,c,x.scale(w),y.scale(h),t,p,seed,alpha);
    }
    private void disk(Kind kind, Vec3 c, Vec3 x, Vec3 y, double r, double angle, double t, double p, double seed, double alpha) {
        if (x.cross(y).dot(eye.subtract(c))<0) x=x.reverse();
        double cos=Math.cos(angle)*r, sin=Math.sin(angle)*r;
        plane(kind,c,x.scale(cos).add(y.scale(sin)),y.scale(cos).subtract(x.scale(sin)),t,p,seed,alpha);
    }
    private void ribbon(Kind kind, Vec3 from, Vec3 to, double width, double t, double p, double seed, double alpha) {
        Vec3 center=from.lerp(to,.5), line=to.subtract(from);
        Vec3 side=line.cross(eye.subtract(center));
        if (side.lengthSqr()<.000001) side=right;
        plane(kind,center,side.normalize().scale(width),line.scale(.5),t,p,seed,alpha);
    }
    private Vec3 ringCenter(int layer) {
        return feet.add(forward.scale(14.6+.08*layer)).add(0,HEIGHTS[layer],0);
    }
    private void staffSeal(double t, double open, double alpha) {
        if (open <= 0) return;
        Vec3 aim=target.add(0,SPARK_HEIGHT,0).subtract(palm).normalize();
        Vec3 across=aim.cross(UP);
        if (across.lengthSqr()<.00001) across=right;
        across=across.normalize();
        // The short-axis plate stays perpendicular to the outbound ray when seen from the hillside.
        disk(Kind.ARRAY,palm.add(aim.scale(2.55)),across,across.cross(aim),.48+1.32*open,
                t*.003,t,open,6,alpha);
    }
    private void array(double t, double alpha) {
        disk(Kind.ARRAY,feet.add(0,.065,0),right,forward,6.25,.0009*t,t,ease(t/34),0,alpha*.78);
        for (int i=0; i<RADII.length; i++) {
            Vec3 tilt=forward.add(0,.055*i-.042,0).normalize();
            double open=ease((t-6-i*9)/30);
            if (open<=0) break;
            double r=RADII[i]*(.26+.74*open);
            double turn=i*.38 + (i%2==0?1:-1)*t*(.0052+i*.0007);
            Vec3 c=ringCenter(i);
            disk(Kind.ARRAY,c,right,tilt,r,turn,t,open,i,alpha*(i==2?.80:1));
            if (i==0) continue;
            for (int j=0; j<5; j++) {
                double a=j*TURN/5+i*.49+t*.008;
                Vec3 v=right.scale(Math.cos(a)).add(tilt.scale(Math.sin(a)));
                Vec3 w=right.scale(Math.cos(a-.40)).add(tilt.scale(Math.sin(a-.40)));
                ribbon(Kind.RAY,ringCenter(i-1).add(w.scale(RADII[i-1]*.88)),c.add(v.scale(r*.88)),
                        .32,t,.18,i+j,alpha*open*.77);
            }
        }
        double gather=ease((t-35)/54);
        Vec3 core=palm;
        // The foreground blue currents cross in front of the gold disks and converge on the staff.
        for (int i=0; i<5; i++) {
            double sign=i%2==0?1:-1;
            Vec3 from=feet.add(right.scale(sign*(2.3+.52*i))).add(forward.scale(.4+i*.48)).add(0,.7+i*.79,0);
            ribbon(Kind.FLOW,from,core,.76+.065*i,t,gather,i,alpha*gather);
        }
        double wide=gather*ease(eye.distanceTo(core)/4.4);
        for (int side=-1;side<=1;side+=2) {
            Vec3 from=feet.add(right.scale(11*side)).subtract(forward.scale(3.6)).add(0,4.7+side,0);
            ribbon(Kind.FLOW,from,core,3.2,t,1,7+side,wide*alpha);
        }
        cel(Kind.CORE,core,.14+.45*gather,.14+.45*gather,t,gather,0,alpha*ease(t/42));
        staffSeal(t,ease((t-122)/38),alpha);
        if (t>=115) {
            double ready=ease((t-115)/45);
            disk(Kind.WAVE,target.add(0,.08,0),right,forward,1.1+ready*.65,0,t,1,2,alpha*.60*ready);
        }
    }
    private void discharge(double t) {
        Vec3 seed=target.add(0,SPARK_HEIGHT,0);
        Vec3 apex=seed.add(0,21,0);
        double surge=ease(t/10);
        cel(Kind.CORE,palm,.56+.94*surge,.60+1.01*surge,t,1,1,1-ease((t-5)/9));
        double travel=ease((t-4)/32);
        Vec3 nose=palm.lerp(apex,travel).add(0,Math.sin(travel*Math.PI)*6.5,0);
        // Rainbow streams leave the hand together, then break into a rain of gold threads.
        for (int i=0;i<7;i++) {
            double old=ease((t-15-i*1.4)/32);
            double s=Math.sin(old*Math.PI);
            Vec3 tail=palm.lerp(apex,old).add(0,s*(6.5+Math.sin(i*2.4)*2.5),0)
                    .add(right.scale(Math.cos(i*2.4)*3*s));
            ribbon(Kind.FLOW,tail,nose,1.2+travel*1.45,t,1,10+i,1-ease((t-38)/13));
        }
        double size=.45+11.5*travel;
        cel(Kind.CORE,nose,size,size,t,1,1,1-ease((t-36)/12));
        double open=ease((t-17)/16), collapse=ease((t-52)/11);
        double halo=open*(1-collapse);
        Vec3 throat=apex.lerp(seed,collapse);
        if (halo<.002) return;
        for (int i=0;i<3;i++) {
            double fill=ease((t-17-i*3)/15);
            Vec3 center=throat.add(0,(i-1)*8*halo,0);
            disk(Kind.ARRAY,center,right,forward,(20+i*13)*halo,t*(i==1?-.026:.035),
                    t,fill,5,halo*fill);
        }
        for (int i=0;i<36;i++) {
            double a=i*2.40+t*.009;
            double r=(7+33*Math.sqrt((i+.5)/36))*halo;
            Vec3 start=throat.add(r*Math.cos(a),8*halo,r*Math.sin(a));
            double progress=ease((t-26-(i*7)%13)/13);
            ribbon(Kind.RAY,start,start.lerp(seed,progress),i%6==0?2.2:.91,t,1,i,halo);
        }
        cel(Kind.CORE,seed,5.5,5.5,t,1,2,halo*ease((t-46)/9));
    }
    private void impact(double t) {
        double frame=t*1.5;
        Vec3 seed=target.add(0,SPARK_HEIGHT,0);
        // Lens beats retain their apparent size as the viewer backs away from the impact.
        double lens=Math.clamp(eye.distanceTo(seed),3,115);
        if (frame<3) { cel(Kind.CORE,seed,lens*.37,lens*.23,t,.3,3,1); return; }
        if (frame<4) { cel(Kind.CROSS,seed,2*lens,2*lens,t,1,0,1); return; }
        if (frame<11) {
            cel(Kind.WAVE,seed,2*lens,2*lens,t,(frame-4)/7,0,1);
            return;
        }
        if (frame<13) { cel(Kind.NEGATIVE,seed,2*lens,2*lens,t,1,0,1); return; }

        double fire=t-13/1.5;
        double grow=1-Math.exp(-fire/5.5), rise=ease((fire-6)/32);
        double scale=ExplosionSpell.RADIUS*grow;
        double crown=SPARK_HEIGHT+scale*(.04+.48*rise);
        if (fire<11) {
            double burst=lens*(.13+.24*ease(fire/5));
            cel(Kind.IGNITION,seed,burst,burst,fire,0,0,1-ease((fire-4)/7));
        }
        Vec3 footprint=new Vec3(ExplosionSpell.RADIUS,0,0);
        plane(Kind.FRAGMENTS,target,footprint,UP,fire,ExplosionCast.WAVE_SPEED,0,1-ease((fire-62)/24));
        plane(Kind.GROUND,target,footprint,UP,fire,ExplosionSpell.front(fire),ExplosionCast.WAVE_SPEED,1-ease((fire-102)/66));
        double rolled=ease((fire-32)/106);
        double capRadius=scale*(.81+.59*rolled)+.038*Math.max(0,fire-138);
        double capHeight=crown+scale*.92*rolled+.103*Math.max(0,fire-138);
        plane(Kind.CLOUD,target,footprint,UP,fire,capRadius,capHeight,
                ease((fire-22)/31)*(1-ease((fire-219)/40)));
        if (fire>=96) return;
        // A fan of incandescent streaks between the rising crown and the excavated bed.
        double plume=ease(fire/7)*(1-ease((fire-40)/24));
        Vec3 normal=eye.subtract(target).multiply(1,0,1).normalize();
        double base=-ExplosionSpell.DEPTH*grow;
        plane(Kind.SKIRT,target.add(0,(crown+base)/2,0),cameraRight(normal).scale(scale*1.23),
                UP.scale((crown-base)/2+3*grow),fire,rise,0,plume);

        double flame=1-ease((fire-42)/24);
        for (int i=0; i<19 && flame>.003; i++) {
            boolean outer=i<11;
            double a=outer ? i*TURN/11 : (i-11)*TURN/8+.42;
            double spread=((outer?.53:.36)+.072*Math.sin(i*5.14))*scale;
            double height=capHeight+((outer?-.03:.17)+.102*Math.sin(i*2.61))*scale;
            double r=1.3+scale*(outer?.38:.43)*(1+.20*Math.sin(i*2.7));
            Vec3 c=target.add(spread*Math.cos(a),height,spread*Math.sin(a));
            cel(Kind.FIRE,c,r*1.26,r*(outer?1.06:1.15),fire,0,i,flame);
        }
        double flare=ease((fire-9)/9)*(1-ease((fire-37)/19));
        Vec3 face=target.add(normal.scale(.74*scale)).add(0,crown,0);
        cel(Kind.ARC,face,.84*scale,.47*scale,fire,1,0,flare);

        // Draw the near and far halves separately, so the column occludes the back of each white ring.
        for (int i=0;i<2;i++) {
            double age=fire-18-i*7;
            if (age<0) continue;
            double radius=scale*(.68+.84*ease(age/21)+.003*age);
            Vec3 c=target.add(0,crown+scale*(.06+.16*i)+age*.05,0);
            double alpha=ease(age/7)*(1-ease((age-41)/29));
            Vec3 along=normal.lengthSqr()<.00001 ? forward : normal;
            // Foreshorten the painted fronts near the horizon; from above they open into full circles.
            double aerial=ease((eye.y-c.y)/Math.max(1,eye.distanceTo(c)));
            double halfDepth=radius*(.13+.37*aerial);
            for (int side=-1;side<=1;side+=2) {
                plane(Kind.WAVE,c.add(along.scale(side*halfDepth)),cameraRight(along).scale(radius),
                        along.scale(halfDepth),fire,side,1,alpha);
            }
        }
    }
    public static double ease(double x) { x=Math.clamp(x,0.,1.); return x*x*(3-2*x); }

    /** The local lens samples the composed scene. A turning player can look away from the flash. */
    public static Plane lens(ExplosionCast c, Vec3 eye, Vec3 gaze, double now) {
        if (c.stage()!=ExplosionCast.Stage.RELEASE) return null;
        double t=now-c.changed();
        if (t<0 || t>=ExplosionCast.IMPACT+88) return null;
        double height=focusHeight(t);
        Vec3 focus=c.target().add(0,height,0);
        double face=ease((gaze.dot(focus.subtract(eye).normalize())-.33)/.54);
        double distance=eye.distanceTo(c.target());
        if (c.waveAge(eye,now)>19) return null;
        if (t<ExplosionCast.POINT) face*=1-ease((eye.distanceTo(c.feet())-6)/15);
        if (face<.003) return null;
        return new Plane(Kind.LENS,focus,UP,UP,t-ExplosionCast.IMPACT,ExplosionCast.WAVE_SPEED,distance,face);
    }

    /** Let the world fall into shadow so the ritual and the hot plume light the scene. */
    public static double exposure(ExplosionCast c, Vec3 feet, Vec3 eye, double now) {
        if (c.stage()==ExplosionCast.Stage.CANCEL && c.changed()<c.opened()) return 0;
        double local=1-ease((Math.min(eye.distanceTo(feet),eye.distanceTo(c.target()))-138)/42);
        double night=.96*local*ease((now-c.opened())/43);
        double t=now-c.changed();
        if (c.stage()==ExplosionCast.Stage.CHANT) return -night;
        if (c.stage()==ExplosionCast.Stage.CANCEL) return -night*(1-ease(t/ExplosionCast.CANCEL_TAIL));
        if (t<ExplosionCast.IMPACT) return -night;
        return night*(1-ease((t-ExplosionCast.IMPACT-121)/108));
    }
}
