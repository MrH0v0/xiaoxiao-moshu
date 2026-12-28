package dev.cleavetime.client;

import dev.cleavetime.moon.MoonPath;
import dev.cleavetime.moon.MoonSignal;
import java.util.Map;
import java.util.HashMap;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import static java.lang.Math.*;

/** A client observes water-relative travel. No input state, entity rotation or velocity is written here. */
public final class MoonPose {
    private MoonPose() {}
    static double sat(double a) { return clamp(a,0,1); }
    static double ramp(double a,double b,double t) {
        double k=sat((t-a)/(b-a));
        return k*k*(3-2*k);
    }
    private static double mix(double a,double b,double k) { return a+(b-a)*k; }
    private static double load(double t,double a,double b,double c,double d) { return ramp(a,b,t)*(1-ramp(c,d,t)); }
    private static final Map<Integer,Stroke> strokes=new HashMap<>();
    private static Level world;

    /** Track a stroke once per client tick. A player can stop, back up or leave before the caster. */
    static final class Stroke {
        MoonSignal river;
        long seen, arrival=-1, joined;
        double distance, before, speed, phase, oldPhase, lateral;
        void observe(MoonSignal r,long join,long tick,Vec3 feet) {
            double d=r.path().progress(feet);
            if (river==null || river.cast()!=r.cast() || river.caster()!=r.caster() || tick>seen+2) {
                joined=join;
                phase=oldPhase=before=speed=0;
                distance=d;
            }
            before=speed;
            oldPhase=phase;
            lateral=feet.subtract(r.path().start()).dot(r.path().side());
            double movement=(d-distance)/MoonPath.SPEED;
            speed=mix(speed,clamp(movement,-1,1),abs(movement)>.1?.42:.34);
            phase+=speed*.285;
            distance=d;
            seen=tick;
            river=r;
            arrival=-1;
        }
        boolean gone(long tick,Vec3 feet) {
            if (seen==tick) return false;
            // Do not turn a cancelled journey, a teleport elsewhere or a lost snapshot into a landing.
            if (distance<river.path().length()-3.1 || feet.distanceToSqr(river.path().end())>3.4) return true;
            if (arrival<0) arrival=tick;
            return tick-arrival>=10;
        }
    }
    static void observe(Level level) {
        if (level!=world) { strokes.clear(); world=level; }
        if (level==null) return;
        long now=level.getGameTime();
        for (var r:MoonSignal.on(level).values()) for (var rider:r.swimmers()) {
            var entity=level.getEntity(rider.actor());
            if (entity!=null) strokes.computeIfAbsent(rider.actor(),k->new Stroke()).observe(r,rider.joined(),now,entity.position());
        }
        strokes.entrySet().removeIf(e->{
            var p=level.getEntity(e.getKey());
            return p==null || e.getValue().gone(now,p.position());
        });
    }
    static Stroke stroke(int id) { return strokes.get(id); }
    static final double DETACH=3.6;
    static final double MOON_RADIUS=.298, VIEW_RADIUS=.162;
    // Shared by the posed model, the last attached frame and the world-space water.
    static final Vec3 PALM_OFFSET=new Vec3(0,-4.74,-3.76);
    enum Act { HOLD,TOSS,RIDE,LAND }
    // Pixel coordinates about the model's feet. Local -Z is forward, +Y is down.
    record Input(Act act,double age,double time,double speed,double phase,double slope,double yaw,
                 double distance,Vec3 pool,int side,boolean main,boolean other,boolean crouching) {
        boolean occupied(int s) { return s==side?main:other; }
    }
    record Body(Input input,double blend,double dip,double force,double reach,double recoil,double swim,
                double drive,double bank,double lean,double twist,double facing,Vec3 belt,Vec3 neck,
                Quaternionf rotation,Vec3 right,Vec3 left) {
        Vec3 wrist(int sign) { return sign==1?right:left; }
        Vec3 cup() {
            Vec3 p=input.other ? wrist(input.side) : right.lerp(left,.5);
            return p.add(PALM_OFFSET);
        }
        boolean carrying() { return input.act==Act.HOLD || input.act==Act.TOSS && input.age<DETACH; }
        double rise() { return input.act==Act.HOLD ? ramp(3.2,8.5,input.age) : 1; }
    }

    static Body body(LivingEntity p,float partial) {
        if (!p.isAlive() || p.isPassenger() || p.isSleeping() || p.isSwimming() || p.isFallFlying()) return null;
        double time=p.level().getGameTime()+(double)partial;
        var held=MoonControls.held(p);
        var riding=MoonControls.riding(p);
        var s=strokes.get(p.getId());
        boolean landed=held==null && riding==null && s!=null && s.arrival>=0;
        if (held==null && riding==null && !landed) return null;
        var r=held!=null?held:riding!=null?riding:s.river;
        if (landed && (p.getDeltaMovement().horizontalDistanceSqr()>.005 || p.isCrouching() || p.isUsingItem())) return null;
        if (held!=null && p.distanceToSqr(r.path().start())>.18) return null;
        int side=p.getMainArm()==HumanoidArm.RIGHT?1:-1;
        Vec3 feet=p.getPosition(partial);
        float yaw=Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot);
        Vec3 local=EaStance.modelPoint(r.source().subtract(feet),yaw,p.getScale()).scale(16);
        if (p.isCrouching()) local=local.add(0,-2.13,0);
        double age=time-r.since();
        Act a=held!=null?Act.HOLD:landed?Act.LAND:r.caster()==p.getId() && age<10?Act.TOSS:Act.RIDE;
        if (a==Act.RIDE) age=time-r.rider(p.getId()).joined();
        if (landed) age=time-s.arrival;
        boolean tracked=s!=null && s.river.cast()==r.cast() && s.river.caster()==r.caster();
        var path=r.path();
        double d=path.progress(feet);
        Vec3 forward=path.point(min(path.rise()+1.49,d+.28),0).subtract(path.point(max(0,min(d,path.rise()+1.35)-.28),0));
        double turn=atan2(-forward.x,forward.z)-toRadians(yaw);
        double grade=atan2(forward.y,forward.horizontalDistance());
        return solve(new Input(a,max(0,age),time,tracked?mix(s.before,s.speed,partial):0,
                tracked?mix(s.oldPhase,s.phase,partial):0,grade,atan2(sin(turn),cos(turn)),
                path.length()-d,local,side,!p.getMainHandItem().isEmpty(),!p.getOffhandItem().isEmpty(),p.isCrouching()));
    }
    private static Vec3 rot(Quaternionf q,Vec3 p) {
        var v=q.transform(new Vector3f((float)p.x,(float)p.y,(float)p.z));
        return new Vec3(v.x,v.y,v.z);
    }
    static Body solve(Input q) {
        double t=q.age;
        boolean scoop=q.act==Act.HOLD, toss=q.act==Act.TOSS, land=q.act==Act.LAND;
        double contact=land ? load(t,0,2.2,2.2,7) : 0;
        double blend=scoop?ramp(0,2.8,t):land?1-ramp(6.25,10,t):toss?1:ramp(0,4,t);
        double dip=scoop?load(t,0,3.5,4.3,8.4):0;
        double depth=clamp((q.pool.y-22)/9,.05,1);
        double push=toss?ramp(0,2.35,t):0;
        double reach=toss?ramp(.95,DETACH,t):0;
        double recoil=toss?load(t,DETACH,4.8,4.8,8):0;
        double swim=toss?ramp(4.4,9.6,t):q.act==Act.RIDE?1:0;
        double drive=ramp(.035,.95,abs(q.speed))*ramp(.32,2.1,q.distance);
        double beat=sin(q.phase), breathe=sin(q.time*.17);
        int side=q.side;
        double direction=scoop?clamp(atan2(-q.pool.x,-q.pool.z),-.78,.78):q.yaw;
        double facing=direction*(scoop?.52:toss?mix(.22,1,swim):land?.55:1);
        double waist=land?.54+contact*.87:mix(1.08+dip*(.7+.55*depth)-push*.98+.28*recoil,
                .88+drive*(1.23-2.27*max(0,sin(q.slope)))+.29*breathe+.24*drive*sin(q.phase*2),swim);
        double forward=land?.72+contact:mix(.12+1.34*dip+push*1.48-.25*recoil,.27+.92*drive,swim);
        double shift=land?.35:mix(-.55+dip*1.15+push*1.28-.22*recoil,-.38*beat*drive,swim);
        Vec3 belt=new Vec3(side*shift,12+waist-(q.crouching?2.13:0),-forward).yRot((float)facing);
        double torso=scoop?.12+(.998+.19*depth)*load(t,.55,4.1,4.65,9.3):
                land?.27+contact*.32:.12+.22*load(t,.1,1.05,1.05,2.5)-.27*ramp(1,3.35,t)+.39*recoil;
        double lean=mix(torso,.36+.055*breathe*(1-drive)+drive*(clamp(1.424-q.slope,.28,1.46)-.36
                +.036*sin(2*q.phase-.23)),swim);
        double bank=side*mix(.037+.055*dip-.125*push,.055*breathe+.365*drive*cos(q.phase-.27),swim);
        // Roll the pulling shoulder into the water; unweight the returning shoulder first.
        double turn=.11*(1-drive)*sin(q.time*.14)+.33*drive*cos(q.phase+.92);
        double twist=side*mix(-.21+.14*dip+.51*ramp(.45,2.9,t)*push-.09*recoil,turn,swim);
        if (land) { bank=side*.1*contact; twist=side*(.19-.31*contact); }
        Quaternionf rotation=new Quaternionf().rotationY((float)facing).rotateZ((float)bank)
                .rotateX((float)lean).rotateY((float)twist);
        Vec3 neck=belt.add(rot(rotation,new Vec3(0,-12,0)));
        var b=new Body(q,blend,dip,push,reach,recoil,swim,drive,bank,lean,twist,facing,belt,neck,rotation,null,null);
        return new Body(q,blend,dip,push,reach,recoil,swim,drive,bank,lean,twist,facing,belt,neck,rotation,
                fist(b,1),fist(b,-1));
    }
    private static Vec3 shoulder(Body b,int side) {
        return b.neck.add(rot(b.rotation,new Vec3(-side*5,2,0)));
    }
    private static double strokePhase(Input q,int side) {
        double a=q.phase+(side==q.side?0:PI);
        if (!q.occupied(side)) return a-.56*sin(a);
        // A loaded fist hangs at reach, presses past the hip, then clears the face on its way out.
        a-=.16;
        return a-.31*sin(a)-.07*sin(2*a);
    }
    private static Vec3 fist(Body b,int side) {
        var q=b.input;
        boolean tool=q.occupied(side);
        double t=q.age;
        var pivot=shoulder(b,side);
        double beat=strokePhase(q,side);
        double stroke=sin(beat), reach=cos(beat);
        double idle=sin(q.time*.17+side);
        // Pull the elbow and handle out of the ribcage on the recovery stroke.
        double wide=tool?.63:.38;
        Vec3 tread=new Vec3(-side*(wide+.23+.14*idle),.73+.14*idle,-.51+.1*idle);
        double width=tool?.55+.21*stroke*stroke+.085*max(0,-stroke):.29+.41*stroke*stroke;
        double down=tool?.135+.64*stroke+.055*reach:.06+(.83-.12*stroke)*stroke;
        double along=tool?.07+1.03*reach:.17+1.16*reach;
        Vec3 pull=new Vec3(-side*width,down,-along).xRot((float)q.slope);
        Vec3 water=tread.lerp(pull,b.drive).yRot((float)b.facing);
        Vec3 gather=new Vec3(-side*(q.other?4.8:2.37),6.4+.36*sin(q.time*.21),-9.5);
        if (q.act==Act.HOLD) {
            double dip=load(t,0,4.4,4.9,10);
            // The source may be five blocks away. Reach the rim and lift its water to meet the hands.
            Vec3 local=q.pool.yRot((float)-b.facing);
            gather=gather.lerp(new Vec3(clamp(local.x*.13,-3.4,3.4)-side*2.4,
                    clamp(local.y-1.3,18,27),clamp(local.z,-18,-14)),dip);
        } else if (q.act==Act.TOSS) {
            gather=gather.add(-side*b.reach*1.45,-9.2*b.reach+2.28*b.recoil+1.8*load(t,0,1,1,2.4),
                    -4*b.reach+.84*b.recoil);
        }
        Vec3 dry=gather.yRot((float)b.facing).subtract(pivot).normalize();
        if (tool) dry=new Vec3(-side*.56,.87,-.48-.31*b.dip).yRot((float)b.facing);
        if (q.act==Act.LAND) dry=new Vec3(-side*(.3+.33*b.lean),1,
                (side==q.side?-.72:.42)*(1-ramp(2,7,t))-(tool?.31:0)).yRot((float)b.facing);
        return pivot.add(dry.lerp(water.normalize(),b.swim).normalize().scale(9.5));
    }
    private static void set(ModelPart p,Vec3 point,Quaternionf rotation,double w) {
        // Interpolate the orientation, never the wrapped Euler components. Derive ZYX from
        // the basis used by ModelPart itself (the bundled JOML versions differ on extraction).
        Quaternionf q=w>=1?rotation:new Quaternionf().rotationZYX(p.zRot,p.yRot,p.xRot).slerp(rotation,(float)w);
        Matrix3f basis=new Matrix3f().set(q);
        double planar=hypot(basis.m00(),basis.m01());
        float x=(float)(planar<1e-6?atan2(-basis.m21(),basis.m11()):atan2(basis.m12(),basis.m22()));
        float y=(float)atan2(-basis.m02(),planar);
        float z=(float)(planar<1e-6?0:atan2(basis.m01(),basis.m00()));
        p.setPos((float)mix(p.x,point.x,w),(float)mix(p.y,point.y,w),(float)mix(p.z,point.z,w));
        p.setRotation(x,y,z);
    }
    static void apply(PlayerModel<?> m,Body b) {
        var q=b.input;
        float w=(float)b.blend;
        set(m.body,b.neck,b.rotation,w);
        var head=m.head;
        head.setPos((float)mix(head.x,b.neck.x,w),(float)mix(head.y,b.neck.y,w),(float)mix(head.z,b.neck.z,w));
        head.xRot+=(float)(w*(.12*b.dip-.19*b.reach*(1-b.swim)+.11*b.recoil+.1*b.lean*b.swim));
        head.zRot-=w*.36f*(float)b.bank;
        head.yRot-=w*.17f*(float)b.twist;
        for (int sign:new int[]{1,-1}) {
            ModelPart arm=sign==1?m.rightArm:m.leftArm;
            var pivot=shoulder(b,sign);
            Vec3 v=b.wrist(sign).subtract(pivot).normalize();
            // Leave the carried item's long axis facing out. The empty palm rolls under the water.
            double grip=.13+b.swim*b.drive*(.26*sin(strokePhase(q,sign)-.45)-.09);
            float roll=(float)(sign*(q.occupied(sign)?grip:mix(.48-.68*b.reach+.22*b.recoil,.26*sin(q.phase-.47),b.swim)));
            var rotation=new Quaternionf().rotationY((float)atan2(-v.x,-v.z))
                    .rotateX((float)-acos(clamp(v.y,-1,1))).rotateY(roll);
            set(arm,pivot,rotation,w);
            foot(sign==1?m.rightLeg:m.leftLeg,sign,b);
        }
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftPants.copyFrom(m.leftLeg);
        m.rightPants.copyFrom(m.rightLeg);
    }
    private static void foot(ModelPart leg,int sign,Body b) {
        var q=b.input;
        boolean lead=sign!=q.side;
        double t=q.age;
        boolean hold=q.act==Act.HOLD, land=q.act==Act.LAND;
        double stride=hold?(lead?ramp(0,3.15,t):ramp(3.1,5.9,t)):1;
        double lift=hold?(lead?1.12:.58)*sin(PI*stride):land?
                (lead?1.64*(1-ramp(0,2,t)):1.48*load(t,1.8,3.8,4,6.2)):
                lead?0:1.26*b.force;
        double toe=mix(0,lead?4.15:-2.6,stride);
        if (land) toe=lead?3.5*(1-ramp(5.5,9,t)):mix(-3.6,1.2,ramp(1.8,6.2,t));
        double floor=q.crouching?24-2/.9375:24;
        var hip=b.belt.add(new Vec3(-1.9*sign,0,0).yRot((float)(b.facing+b.twist*.28)));
        Vec3 sole=new Vec3(-sign*(1.9+.62*stride),floor-lift,-toe).yRot((float)b.facing);
        Vec3 v=sole.subtract(hip);
        // The support point is the lowest corner of the four-pixel boot, not its center.
        double dy=v.y;
        double pitch=0, roll=0, length=12;
        for(int i=0;i<6;i++) {
            length=sqrt(v.x*v.x+dy*dy+v.z*v.z);
            pitch=asin(v.z/length);
            roll=atan2(-v.x,dy);
            dy=v.y-2*(abs(sin(roll))+abs(cos(roll)*sin(pitch)));
        }
        var plant=new Quaternionf().rotationZ((float)roll).rotateX((float)pitch);
        double kick=(lead?1:-1)*sin(2*q.phase-.81);
        double angle=mix(.41+.18*sign*sin(q.time*.19),clamp(1.39-q.slope,.32,1.43)+.26*kick,b.drive);
        var swim=new Quaternionf().rotationY((float)b.facing).rotateZ(sign*.13f).rotateX((float)angle);
        set(leg,hip,plant.slerp(swim,(float)b.swim),b.blend);
        leg.yScale=(float)mix(leg.yScale,mix(length/12,1,b.swim),b.blend);
    }

    static Vec3 viewCup(Body b) {
        int hand=b.input.side;
        Vec3 center=view(b,hand).wrist();
        if (!b.input.other) center=center.lerp(view(b,-hand).wrist(),.5);
        return center.add(0,.148-.126*(1-b.rise()),-.121);
    }
    record View(Vec3 shoulder,Vec3 wrist,double roll) {}
    static View view(Body b,int sign) {
        var q=b.input;
        boolean tool=q.occupied(sign);
        double beat=strokePhase(q,sign);
        double idle=sin(q.time*.15+sign*.8);
        double spread=tool?.41:.157;
        double sweep=b.drive*sin(beat);
        double dip=q.act==Act.HOLD?load(q.age,0,4.4,4.85,10):0;
        double scoop=q.act==Act.HOLD?ramp(0,3.85,q.age):1;
        double settle=q.act==Act.LAND?ramp(0,7,q.age):0;
        Vec3 dry=new Vec3(sign*(spread+.27*(1-scoop)+.09*b.reach+.06*b.recoil),
                -.36-.21*(1-scoop)-.19*dip+.016*idle+.19*b.reach-.11*b.recoil,
                -.72-.22*dip-.36*b.reach+.18*b.recoil);
        if (tool) dry=new Vec3(sign*.41,-.42-.09*dip,-.67-.08*b.reach);
        double outward=tool?.41+.105*sweep*sweep-.032*sweep:.41+.14*sweep;
        Vec3 wet=new Vec3(sign*(outward+.03*idle),-.43+.05*idle-(tool?.114:.135)*sweep,
                -.66-(tool?.217:.32)*b.drive*cos(beat));
        var shoulder=new Vec3(sign*(.46+.033*sweep),-.62-.045*b.dip,-.035);
        Vec3 grip=dry.lerp(wet,b.swim);
        if (q.act==Act.LAND) grip=new Vec3(sign*.42,-.49+.08*load(q.age,0,2.4,2.4,5.6)-settle*.12,-.62+.14*settle);
        double turn=tool?.20*b.drive*sin(beat-.45):.13*sweep;
        return new View(shoulder,grip,sign*(turn-.08*dip+.07*b.recoil));
    }
}
