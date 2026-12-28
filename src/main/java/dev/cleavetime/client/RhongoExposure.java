package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.rhongo.LanceMove;
import dev.cleavetime.rhongo.RhongoSignal;
import dev.cleavetime.rhongo.RhongoSignal.Phase;
import dev.cleavetime.rhongo.Rhongomyniad;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import static dev.cleavetime.client.RhongoStance.ease;

/** One light field per view. The depth pass and the field of the equipped hand
 * have different projection matrices. Never take a screen-space point for a block. */
record RhongoExposure(int kind, double time, Vec3 source, Vec3 end, double scale, double weight, boolean owner,
                      double radius,double width,double clock) {
    private RhongoExposure(int kind,double time,Vec3 start,Vec3 finish,double scale,double weight,boolean owner) {
        this(kind,time,start,finish,scale,weight,owner,0,0,time);
    }
    static final int DRAW=0, BIRTH=1, CALL=2, SKY=3, DIRECT=4, HIT=5, PIERCE=6, BLOCK=7;
    record Hand(Vec3 grip,Vec3 tip) {}
    private static Hand hand;
    // Vanilla renders the level and the hand with different lenses.
    static double worldToHand=1;
    static Vec3 inHand(net.minecraft.client.Camera camera,Vec3 delta) {
        var v=delta.toVector3f().rotate(new org.joml.Quaternionf(camera.rotation()).conjugate());
        return new Vec3(v.x*worldToHand,v.y*worldToHand,v.z);
    }

    static Hand takeHand() {
        var drawn=hand;
        hand=null;
        return drawn;
    }

    static void arm(PoseStack pose,Vec3 grip,Vec3 point) {
        var model=pose.last().pose();
        hand=new Hand(new Vec3(model.transformPosition(new Vector3f((float)grip.x,(float)grip.y,(float)grip.z))),
                new Vec3(model.transformPosition(new Vector3f((float)point.x,(float)point.y,(float)point.z))));
    }

    static Vec3 seat(LivingEntity caster,float partial) {
        return Rhongomyniad.predictSocket(caster,partial).add(0,.035*caster.getScale(),0);
    }

    static RhongoExposure sample(RhongoSignal s,RhongoSignal stroke,double t,LivingEntity caster,Vec3 camera,Vec3 target,
                                 float partial,boolean owner) {
        if(s.phase()==Phase.IDLE) {
            var hit=s.contact();
            if(hit==null) return null;
            double elapsed=t+(s.started()-hit.tick());
            if(elapsed<0 || elapsed>=4) return null;
            Vec3 centre=hit.at().subtract(camera);
            double falloff=1-ease((centre.length()-9)/15);
            if(falloff<=.001) return null;
            // The final hit and REST travel together. Get the direction of
            // that beat from the cached swing, including on the last frame.
            var swing=stroke!=null && stroke.sequence()==s.sequence()?stroke:s;
            var move=swing.move();
            boolean finisher=move==LanceMove.EXTRA && hit.beat()==4;
            boolean heavy=finisher || move==LanceMove.CHARGE || move==LanceMove.HEAVY;
            int kind=hit.blocked()?BLOCK:s.manifested() || heavy?PIERCE:HIT;
            Vec3 axis=swing.facing().yRot((float)Math.toRadians(move.yaw(hit.beat())));
            return new RhongoExposure(kind,elapsed,centre,centre.add(axis),finisher?1.36:1,falloff,owner);
        }
        // Only the phase participates in the hold. Contact timestamps above keep their own clock.
        t=s.effectAge(t);
        double unit=caster==null?1:caster.getScale();
        var phase=s.phase();
        if (phase==Phase.TAKE || phase==Phase.REPLANT) return null;
        Vec3 p=s.planted()?s.socket().subtract(camera):caster==null ? null : seat(caster,partial).subtract(camera);
        if(phase==Phase.MANIFEST || phase==Phase.PROJECT || phase==Phase.AIM && s.manifested()) {
            if(p==null) return null;
            int kind=phase==Phase.PROJECT ? DRAW : phase==Phase.MANIFEST ? BIRTH : CALL;
            double range=kind==DRAW ? 10 : 31;
            double power=1-ease((p.length()/unit-range*.54)/(range*.46));
            if(power<=.001) return null;
            Vec3 end=p.add(0,1.37*unit,0);
            return new RhongoExposure(kind,t,p,end,unit,power,owner);
        }
        boolean lock=phase==Phase.LOCK, flash=phase==Phase.FLASH;
        if(s.noble() || lock && s.manifested()) {
            if(target==null) return null;
            double deck=RhongoSignal.cloudBase(s.skyLimit());
            double clock=lock ? -1 : flash ? Rhongomyniad.DESCENT+t : t;
            double h=deck*(1-RhongoSignal.descent(Math.clamp(clock/Rhongomyniad.DESCENT,0,1)));
            double light=(1-ease((target.length()-354)/286))*Math.min(1,deck/25);
            if (lock) light*=ease((t+1)/8);
            return light>.001?new RhongoExposure(SKY,clock-Rhongomyniad.DESCENT,target,target.add(0,h,-.193*h),deck,light,owner,
                    Rhongomyniad.radius(13,s.height()),flash?RhongoRemesh.front(s.started(),partial):0,Rhongomyniad.faultPhase(s.base())):null;
        }
        if(p==null && s.launchOffset()==null) return null;
        double stage=phase==Phase.AIM?t:lock?Rhongomyniad.AIM:
                Rhongomyniad.AIM+(flash?Rhongomyniad.BEAM:0)+t;
        double fire=stage-Rhongomyniad.AIM-Rhongomyniad.FIRE;
        Vec3 start=target!=null && s.launchOffset()!=null ? target.add(s.launchOffset()) : caster.getEyePosition(partial).add(0,caster.getVehicle()==null?-.18:-.85,0).subtract(camera);
        Vec3 lane=target==null?Vec3.ZERO:target.subtract(start);
        double range=start.add(lane.scale(Math.clamp(-start.dot(lane)/Math.max(.01,lane.lengthSqr()),0,1))).length();
        double power=(1-ease((range-136)/246))*(1-ease((fire-47)/21));
        // Before the pivot we need two anchors for the moving mantle of fire:
        // the feet and the palm. The release swaps these for the fixed shot line.
        Vec3 end=target==null?start:target.add(0,.16,0);
        if (stage<=Rhongomyniad.AIM && caster!=null) {
            // Before a shot exists encode the horizontal bearing. The ground
            // sits 1.36 below the palm and is not the direction of the opening.
            var aim=Rhongomyniad.sight(caster.getYRot(),0);
            end=start.add(aim.x,-1.36,aim.z);
        }
        int seals=phase==Phase.AIM || lock?s.rings():s.spent();
        double height=phase==Phase.AIM?48:s.height();
        return power>.001?new RhongoExposure(DIRECT,stage,start,end,unit,power,owner && !s.hasFollowup(),
                Rhongomyniad.radius(seals,(int)height),Math.min(height*.64,Rhongomyniad.beamWidth(seals)),(s.started()+t)%720.):null;
    }

    boolean handLight() {
        return owner && (kind==BIRTH && time<Rhongomyniad.STAMP || kind==DRAW || kind==DIRECT && time<=68);
    }
}
