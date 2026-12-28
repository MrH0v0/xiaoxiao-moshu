package dev.cleavetime.client;

import dev.cleavetime.flower.FlowerSignal.Stage;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The model's Y points down. Forward travel is -Z. Positions are pixels except for View. */
final class FlowerMotion {
    private FlowerMotion() {}

    static double ease(double a,double b,double t) {
        double u=Math.clamp((t-a)/(b-a),0,1);
        return u*u*(3-2*u);
    }
    static double pulse(double a,double b,double c,double d,double t) {
        return ease(a,b,t)*(1-ease(c,d,t));
    }
    static double mix(double a,double b,double f) { return a+(b-a)*f; }

    record Bone(Vec3 pos,double pitch,double yaw,double roll,double scale) {
        Quaternionf rotation() { return new Quaternionf().rotationZYX((float)roll,(float)yaw,(float)pitch); }
        Vec3 point(double x,double y,double z) {
            var v=rotation().transform(new Vector3f((float)x,(float)(scale*y),(float)z));
            return pos.add(v.x,v.y,v.z);
        }
        double sole() {
            double y=-Double.MAX_VALUE;
            for (int x=-2;x<=2;x+=4) for (int z=-2;z<=2;z+=4) y=Math.max(y,point(x,12,z).y);
            return y;
        }
        Vec3 wrist() { return point(0,9.5,0); }
    }

    record View(Vec3 shoulder,Vec3 wrist,double roll) {}
    record Pose(Stage stage,double age,int hand,double weight,double plant,double follow,
                double pelvis,double chest,double shoulder,double turn,double guide,
                Vec3 hip,Bone torso,Bone head,Bone lead,Bone rear,Bone main,Bone other,
                View near,View far,double knot,double crownLift) {}

    // Account for the lowest corner of the four-pixel-wide boot, not just its centre.
    private static Bone leg(Vec3 hip,int side,double stride,double lift,double width,double swivel) {
        Vec3 pivot=hip.add(side*1.9,0,-side*swivel);
        double dx=width*side-pivot.x, dz=-stride-pivot.z;
        double available=24-lift-pivot.y, dy=available;
        // Rz(roll) Rx(pitch) maps the vertical shin onto the boot's centre.
        double pitch=Math.atan2(dz,Math.hypot(dx,dy)),roll=Math.atan2(-dx,dy);
        for (int i=0;i<5;i++) {
            dy=available-2*(Math.abs(Math.sin(roll))+Math.abs(Math.cos(roll)*Math.sin(pitch)));
            pitch=Math.atan2(dz,Math.hypot(dx,dy)); roll=Math.atan2(-dx,dy);
        }
        return new Bone(pivot,pitch,0,roll,Math.sqrt(dx*dx+dy*dy+dz*dz)/12);
    }

    // Keep a consistent ZYX round trip across versions. The pitch denominator
    // in 1.21.1's bundled JOML 1.10.5 getEulerAnglesZYX uses +y*y here.
    static Vector3f angles(Quaternionf q) {
        double x=q.x,y=q.y,z=q.z,w=q.w;
        return new Vector3f((float)Math.atan2(y*z+w*x,.5-x*x-y*y),
                (float)Math.asin(Math.clamp(2*(w*y-x*z),-1,1)),
                (float)Math.atan2(x*y+w*z,.5-y*y-z*z));
    }

    private static Bone arm(Bone torso,int side,double raise,double sweep,double supinate,double lift) {
        Vec3 pivot=torso.point(-5*side,2-lift,0);
        // Turn around the long axis last: the wrist rolls without orbiting its socket.
        var orientation=new Quaternionf().rotationY((float)(side*sweep)).rotateX((float)-raise)
                .rotateY((float)(side*supinate));
        var e=angles(orientation);
        return new Bone(pivot,e.x,e.y,e.z,1);
    }

    static Pose sample(Stage stage,double t,double held,int hand,double headYaw,double headPitch,
                       double footing,boolean free) {
        boolean hover=stage==Stage.HAND || stage==Stage.WIND || stage==Stage.PREVIEW;
        boolean field=stage==Stage.FIELD, tie=stage==Stage.CROWN, study=stage==Stage.STUDY;
        boolean cancel=stage==Stage.SETTLE;
        double inhale=hover?t:held;
        double w=hover?ease(0,5,t):cancel?ease(0,5,held)*(1-ease(0,10,t))
                :field?1-ease(18,26,t):tie?pulse(-1,4,28,36,t)
                :pulse(-1,3,study?15:9,study?23:16,t);
        double ground=Math.clamp(footing,0,1);
        double load=ease(6,22,inhale);
        boolean drawing=hover || field || cancel;
        double scent=drawing?pulse(1,10,13,22,inhale):0;
        double fold=drawing?ease(12,23,inhale):0;
        double breath=Math.sin((inhale-17)*.18)*ease(14,23,inhale);
        double back=ease(2,9,inhale), front=ease(9,17,inhale);
        double hipPush=field?ease(0,4.5,t):0;
        double rollThrough=field?ease(1.1,6,t):0;
        double spread=field?ease(2.5,7.5,t):0;
        double flick=field?ease(4,8.5,t):0;
        double answer=field?ease(5.5,11,t):0;
        double catchHand=field?pulse(6.5,8.7,8.7,13.2,t):0;
        double release=field?ease(11,22,t):0;
        double steep=study?pulse(0,6,7,16,t):tie?pulse(0,5,6,14,t):0;
        double cradle=study?pulse(4,12,13,21,t):0;
        double knot=tie?ease(3,19,t):0;
        double crownLift=tie?ease(15,24,t):0;
        double sway=0, travel=0, sink=0, tilt=0, twist=0, bank=0;
        double lead=0,rear=0,upFront=0,upBack=0;
        double mainRaise,mainOpen,palm,assist,otherOpen,otherPalm;
        if (hover || field || cancel) {
            double land=field?ease(10,16,t):0, together=field?ease(16,23,t):0;
            rear=-3.51*back*(1-land);
            lead=3.49*front*(1-together);
            upBack=4*back*(1-back)*.84+4*land*(1-land)*.80;
            upFront=4*front*(1-front)*.75+4*together*(1-together)*.72;
            if (cancel) { upBack*=w; upFront*=w; }
            // The blossom comes to the nose, folds against the chest, then the
            // wrist skims across the hip. The other hand balances the shift.
            sway=(.42*pulse(0,4,6,11,inhale)-.89*load+1.83*hipPush)*(1-release);
            travel=(.38*scent-1.48*load+3.37*hipPush)*(1-release);
            sink=.32*back+.60*fold+.29*(field?pulse(0,3,4,9,t):0)-.074*breath;
            tilt=.185*scent-.012*load+.275*rollThrough-.128*answer;
            twist=.326*load-.76*rollThrough+.145*answer-.105*scent;
            bank=.075*load-.185*rollThrough+.068*answer+.05*scent;
            mainRaise=.30+.82*scent+.86*load-.49*spread+.245*catchHand+.024*breath;
            mainOpen=.13-.42*scent-.59*load+1.65*spread+.14*catchHand;
            palm=-.98*scent-.93*load+1.59*flick-.16*catchHand;
            assist=.085+.23*scent+.38*load-.84*answer+.085*catchHand;
            otherOpen=.17-.20*load+.68*answer;
            otherPalm=-.41*load+.59*answer;
            if(field) {
                mainRaise*=1-.63*ease(10,20,t);
                assist*=1-.80*ease(13,21,t);
                tilt*=1-release; twist*=1-release; bank*=1-release;
                mainOpen*=1-.77*release; otherOpen*=1-.66*ease(13,22,t);
            }
        } else if (tie) {
            double tuck=pulse(4,10,12,21,t);
            tilt=.28*steep-.115*crownLift;
            twist=.12*Math.sin(knot*6.28); bank=-.09*steep;
            travel=1.07*steep; sink=.91*steep+.34*pulse(17,22,24,29,t);
            mainRaise=1.10+.64*tuck+1.39*crownLift;
            assist=1.03+.55*tuck+1.39*ease(16,25,t);
            mainOpen=-.14-.24*tuck+.22*Math.sin(knot*6.28)+.29*crownLift;
            otherOpen=-.14-.24*tuck-.18*Math.sin(knot*6.28)+.31*crownLift;
            palm=-.72+.53*knot; otherPalm=-.21-.34*knot;
            mainRaise*=1-.68*ease(24,33,t); assist*=1-.72*ease(25,34,t);
        } else {
            double offer=study?cradle:pulse(0,5,6,14,t);
            double reach=study?steep:pulse(0,4,5,10,t);
            lead=1.58*reach;
            upFront=.52*4*reach*(1-reach);
            travel=1.04*reach; sink=.98*steep+.30*reach; sway=-.69*reach;
            tilt=(study?.53:.23)*reach; twist=-.20*reach+.13*offer; bank=.12*reach;
            mainRaise=.43+.28*reach+1.02*offer; mainOpen=.13-.31*offer;
            palm=-1.12*offer; assist=-.29*reach+.63*offer; otherOpen=.43; otherPalm=.08;
        }
        double planted=w*ground;
        Vec3 hip=new Vec3(hand*sway*planted,12+sink*planted,-travel*planted);
        double swivel=.50*twist*hand*planted;
        Bone leadBone=leg(hip,hand,lead*planted,upFront*planted,1.9+.70*planted,swivel);
        Bone rearBone=leg(hip,-hand,rear*planted,upBack*planted,1.9+.67*planted,swivel);
        double upper=w*(.60+.40*ground);
        double facing=(hand*twist+Math.clamp(headYaw,-.7,.7)*.37)*upper;
        var rot=new Quaternionf().rotationZYX((float)(hand*bank*upper),(float)facing,(float)(tilt*upper));
        var neck=hip.add(new Vec3(rot.transform(new Vector3f(0,-12,0))));
        var torso=new Bone(neck,tilt*upper,facing,hand*bank*upper,1);
        double nod=.31*steep-.12*cradle+.25*(tie?pulse(18,22,24,30,t):0)
                +.295*scent+.127*fold-.216*rollThrough+.09*answer;
        var head=new Bone(neck,Math.clamp(headPitch+nod*upper,-1.42,1.32),
                headYaw-hand*twist*upper*.18,-hand*bank*.31*upper,1);
        double follow=.26*load-.41*spread+.31*answer+.18*scent;
        double align=Math.clamp(headYaw,-.74,.74)*hand*.49;
        var main=arm(torso,hand,mainRaise+Math.clamp(-headPitch,-.21,.23)*.55,
                mainOpen+align,palm,follow);
        var other=arm(torso,-hand,assist,otherOpen-align,otherPalm,follow*.72);
        // Keep the palm contact point in the lower part of the view. The later wrist
        // release and the braking overshoot follow the same clocks as the body.
        double nearX=.43-.194*load+.34*spread+.073*catchHand-.19*scent-.16*cradle;
        double nearY=-.48+.17*load-.125*spread+.088*catchHand+.013*breath+.221*scent+.264*cradle;
        double nearZ=-.58-.024*load-.36*spread+.14*flick+.085*catchHand+.043*scent-.14*cradle;
        double farX=.48-.14*load+.35*answer,farY=-.55+.104*load-.21*answer,farZ=-.58-.079*load;
        if (drawing) {
            // After the sniff keep the folded bud to one side of the sight line.
            // The wrist rises through the outward stroke, then brakes and falls.
            double ready=ease(15,23,inhale);
            nearX+=.061*ready-.075*spread-.022*catchHand;
            nearY+=.126*ready+.119*spread+.036*rollThrough*(1-flick)-.024*catchHand;
            nearZ-=.053*ready-.036*spread;
            farX+=.052*ready-.066*answer;
            farY+=.143*ready+.132*answer;
            farZ-=.056*ready+.10*answer;
        }
        if(tie) {
            nearX=.21+.115*Math.sin(knot*6.28)+.16*crownLift; farX=.24-.078*Math.sin(knot*6.28)+.13*crownLift;
            nearY=-.38+.25*knot+.43*crownLift; farY=nearY-.05;
            nearZ=farZ=-.68+.11*crownLift;
        } else if(stage==Stage.SHORT) {
            nearY+=.25*pulse(0,5,6,13,t); nearZ-=.27*pulse(0,4,5,12,t);
        }
        double viewWeight=w*(1-release*.68);
        var view=new View(new Vec3(hand*(.48-.057*rollThrough),-.64,-.03),
                new Vec3(hand*mix(.51,nearX,viewWeight),mix(-.68,nearY,viewWeight),mix(-.51,nearZ,viewWeight)),palm*w);
        var second=new View(new Vec3(-hand*.48,-.63,-.035),
                new Vec3(-hand*mix(.62,farX,viewWeight),mix(-.72,farY,viewWeight),mix(-.5,farZ,viewWeight)),otherPalm*w);
        return new Pose(stage,t,hand,w,planted,free?w:0,hipPush,rollThrough,spread,flick,answer,
                hip,torso,head,leadBone,rearBone,main,other,view,second,knot,crownLift);
    }
}
