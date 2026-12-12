package dev.cleavetime.explosion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** World-space arrays and cel effects shared by the game and the offscreen preview. */
public final class ExplosionScene {
    public enum Kind { ARRAY, FLOW, CORE, WAVE, FIRE, CROSS, NEGATIVE, RAY, EJECTA, GROUND, EXPOSURE, ARC, IGNITION,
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
        double span=.32+.68*ease((target.distanceTo(feet)-8)/57);
        Vec3 apex=seed.add(0,10+11*span,0);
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
        double size=.45+9.6*span*travel;
        cel(Kind.CORE,nose,size,size,t,1,1,1-ease((t-36)/12));
        double open=ease((t-17)/16), collapse=ease((t-52)/11);
        double halo=open*(1-collapse);
        Vec3 throat=apex.lerp(seed,collapse);
        if (halo<.002) return;
        for (int i=0;i<3;i++) {
            double fill=ease((t-17-i*3)/15);
            Vec3 center=throat.add(0,(i-1)*8*span*halo,0);
            disk(Kind.ARRAY,center,right,forward,(20+i*13)*span*halo,t*(i==1?-.026:.035),
                    t,fill,5,halo*fill);
        }
        for (int i=0;i<36;i++) {
            double a=i*2.40+t*.009;
            double r=(7+33*Math.sqrt((i+.5)/36))*span*halo;
            Vec3 start=throat.add(r*Math.cos(a),8*span*halo,r*Math.sin(a));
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

        double fire=Math.max(0,t-(ExplosionCast.IMPACT-ExplosionCast.POINT));
        double radius=ExplosionSpell.RADIUS;
        double rise=ease((fire-12)/57), roll=ease((fire-36)/97);
        double swell=1-Math.pow(1-Math.clamp(fire/32,0.,1.),3);
        double capRadius=1+radius*(.70*swell+.46*roll)+.028*Math.max(0,fire-128);
        double capHeight=SPARK_HEIGHT+radius*(.12*swell+.63*rise+.54*roll)+.068*Math.max(0,fire-124);
        Vec3 footprint=new Vec3(radius,0,0);
        plane(Kind.FRAGMENTS,target,footprint,UP,fire,ExplosionCast.WAVE_SPEED,0,1-ease((fire-104)/53));
        plane(Kind.GROUND,target,footprint,UP,fire,ExplosionSpell.front(fire),ExplosionCast.WAVE_SPEED,1-ease((fire-79)/55));
        plane(Kind.CLOUD,target,footprint,UP,fire,capRadius,capHeight,1-ease((fire-178)/79));

        // A brief, tightly contained fuse. The growing fire and the cap are the same volume.
        if (fire<9) {
            double core=Math.min(.49*lens,1.3+capRadius*1.42);
            cel(Kind.FIRE,seed,core,core,fire,0,3,1-ease((fire-1)/6));
            cel(Kind.IGNITION,seed,core*1.64,core*1.64,fire,0,0,1-ease(fire/8));
        }
        if (fire>=108) return;
        double distance=eye.subtract(target).horizontalDistance();
        // Fan out from several points along the moving impact front. Each jet has its own
        // launch time and disappears from the base first as its crest falls back to earth.
        for (int i=0;i<29 && fire<45;i++) {
            double delay=2+(i*13)%9, age=fire-delay;
            if (age<=0 || age>33) continue;
            double angle=i*2.39996+.09*Math.sin(3*i);
            Vec3 outward=new Vec3(Math.cos(angle),0,Math.sin(angle));
            double height=.96+.58*Math.sin(i*2.82);
            Vec3 base=target.add(outward.scale(ExplosionCast.WAVE_SPEED*delay)).add(0,-1.4,0);
            Vec3 tip=base.add(outward.scale(age*(1.28-.48*height))).add(0,age*(height*1.42-.035*age),0);
            ribbon(Kind.EJECTA,base.lerp(tip,ease((age-8)/19)),tip,.42+height*.95,
                    age,height,i,ease(age/3)*(1-ease((age-9)/13))*ease(eye.distanceTo(tip)/14));
        }
        Vec3 normal=eye.subtract(target).multiply(1,0,1).normalize();
        if (normal.lengthSqr()<.00001) normal=forward;
        double exterior=ease((distance-capRadius*.78)/(capRadius*.68));
        double flare=ease((fire-6)/6)*(1-ease((fire-34)/17))*exterior;
        Vec3 face=target.add(normal.scale(.92*capRadius)).add(0,capHeight,0);
        cel(Kind.ARC,face,capRadius*1.13,capRadius*.84,fire,1,0,flare);

        // Wind shears peel off from the crown at staggered heights and flatten as they spread.
        for (int i=0;i<2;i++) {
            double age=fire-14-i*19;
            if (age<0 || age>60) continue;
            double ring=capRadius*(.94+.90*ease(age/32)+.004*age);
            Vec3 c=target.add(0,capHeight*(.77+.18*i)+age*.16,0);
            double alpha=ease(age/7)*(1-ease((age-27)/32))*ease((distance-18)/38);
            double halfDepth=ring*(.12+.36*ease((eye.y-c.y)/Math.max(1,eye.distanceTo(c))));
            Vec3 along=normal.scale(halfDepth);
            Vec3 across=cameraRight(normal).scale(ring).add(0,ring*(i==0?.044:-.074),0);
            for (int side=-1;side<=1;side+=2)
                plane(Kind.WAVE,c.add(along.scale(side)),across,along,fire,side,1,alpha);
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
    public static double exposure(ExplosionCast c, Vec3 feet, Vec3 eye, Vec3 gaze, double now) {
        if (c.stage()==ExplosionCast.Stage.CANCEL && c.changed()<c.opened()) return 0;
        double local=1-ease((Math.min(eye.distanceTo(feet),eye.distanceTo(c.target()))-138)/42);
        double facing=ease((gaze.dot(c.target().subtract(eye).normalize())+.25)/.9);
        double night=.88*local*facing*ease((now-c.opened())/43);
        double t=now-c.changed();
        if (c.stage()==ExplosionCast.Stage.CHANT) return -night;
        if (c.stage()==ExplosionCast.Stage.CANCEL) return -night*(1-ease(t/ExplosionCast.CANCEL_TAIL));
        if (t<ExplosionCast.IMPACT) return -night;
        return night*(1-ease((t-ExplosionCast.IMPACT-19)/67));
    }
}
