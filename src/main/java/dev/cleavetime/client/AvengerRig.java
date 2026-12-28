package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.avenger.EmberCue;
import dev.cleavetime.avenger.EmberSignal.Move;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static dev.cleavetime.client.AvengerMotion.*;
import static dev.cleavetime.client.AvengerSculpt.*;

final class AvengerRig {
    private AvengerRig() {}
    static EmberCue action(LivingEntity p) {
        if(!p.isAlive() || p.isInvisible() || p.isSleeping() || p.isPassenger() || p.isVisuallySwimming()
                || p.isFallFlying() || !p.getMainHandItem().isEmpty() || p.isUsingItem()) return null;
        return AvengerEffects.cue(p);
    }
    static int hand(LivingEntity actor) { return actor.getMainArm()==HumanoidArm.RIGHT?1:-1; }
    static Pose sampleActor(LivingEntity p,float partial,EmberCue v) {
        double time=p.level().getGameTime()+partial;
        if(time>=v.until() || time<v.start()-1.01 || v.prints().isEmpty()) return null;
        double still=1-.73*smooth((p.walkAnimation.speed(partial)-.11)/.70);
        // A teleport also spikes vanilla walkAnimation. Only real movement out of
        // the landing needs to reclaim the legs while the braking foot is planted.
        double planted=1-ramp(p.position().distanceToSqr(v.prints().getLast().to()),.0036,.16);
        double feet=p.onGround()?Math.max(planted,still):.12;
        double floor=p.isCrouching()?24-2/.9375:24;
        double angle=Math.toRadians(Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot));
        Pose sample=user(v,time,hand(p),angle,floor,feet);
        return sample.strength()>.004?sample:null;
    }
    static boolean pose(PlayerModel<?> m,LivingEntity p,float partial) {
        EmberCue v=action(p);
        if(v==null) return false;
        Pose s=sampleActor(p,partial,v);
        if(s==null) return false;
        SwordEffects.preserveStance(m);
        apply(m,s,p.getOffhandItem().isEmpty());
        return true;
    }
    private static float lerp(float from,double to,double blend) { return (float)(from+(to-from)*blend); }
    private static float rotate(float from,double to,double blend) {
        return (float)(from+Math.IEEEremainder(to-from,Math.PI*2)*blend);
    }
    private static void aim(ModelPart part,Bone bone,double weight,double length) {
        Vec3 at=bone.at();
        part.setPos(lerp(part.x,at.x,weight),lerp(part.y,at.y,weight),lerp(part.z,at.z,weight));
        part.setRotation(rotate(part.xRot,Math.atan2(bone.y().z,bone.z().z),weight),
                rotate(part.yRot,Math.asin(Math.clamp(-bone.x().z,-1,1)),weight),
                rotate(part.zRot,Math.atan2(bone.x().y,bone.x().x),weight));
        part.yScale=lerp(part.yScale,length,weight);
    }
    static void apply(PlayerModel<?> m,Pose s,boolean free) {
        double w=s.strength(),plant=s.balance();
        aim(m.body,s.body(),w,1);
        Vec3 neck=s.head().at();
        m.head.setPos(lerp(m.head.x,neck.x,w),lerp(m.head.y,neck.y,w),lerp(m.head.z,neck.z,w));
        // React only to the torso twist. Vanilla already owns the look yaw and pitch.
        Vec3 down=s.body().y(), right=s.head().x(), forward=s.head().z();
        m.head.xRot+=w*down.dot(forward)*.17;
        m.head.yRot+=w*Math.atan2(s.body().x().dot(forward),s.body().x().dot(right))*.19;
        m.head.zRot+=w*down.dot(right)*.19;
        if(plant>.001) {
            aim(m.leftLeg,s.left(),plant,s.left().length()/12);
            aim(m.rightLeg,s.right(),plant,s.right().length()/12);
        }
        for(int side:new int[]{-1,1}) {
            if(!free && side!=s.hand()) continue;
            Bone b=s.arm(side).upper();
            // A vanilla arm runs from -2 to +10. Hide its last pixel inside the articulated cuff.
            aim(side>0?m.rightArm:m.leftArm,b.move(b.point(side*.86,0,0)),w,b.length()/9.75);
        }
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.leftPants.copyFrom(m.leftLeg);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightSleeve.copyFrom(m.rightArm);
    }

    private static Ink facets(PoseStack stack,MultiBufferSource buffers,double scale,boolean radiant) {
        var out=buffers.getBuffer(radiant?EaPressure.RADIANCE:RenderType.debugQuads());
        var matrix=stack.last().pose();
        return (a,b,c,d,rgb,alpha,outer)->{
            for(int i=0;i<4;i++) {
                Vec3 v=i==0?a:i==1?b:i==2?c:d;
                out.addVertex(matrix,(float)(v.x*scale),(float)(v.y*scale),(float)(v.z*scale))
                        .setColor(rgb>>16&255,rgb>>8&255,rgb&255,i<2 || outer<0?alpha:outer);
            }
        };
    }
    // On hand-back to walking, the upper arm grows back to 12 px. Slide each bracer onto
    // that actual sleeve instead of leaving a fading fist floating at the old elbow.
    static Bone socket(ModelPart arm,Bone fore,int side,double strength) {
        if(strength>.999) return fore;
        var rotate=new Quaternionf().rotationZYX(arm.zRot,arm.yRot,arm.xRot);
        var offset=rotate.transform(new Vector3f(-side*.86f,(float)(9.75*arm.yScale-(1-strength)*5.4),0));
        Vec3 start=new Vec3(arm.x+offset.x,arm.y+offset.y,arm.z+offset.z);
        var axis=rotate.transform(new Vector3f(0,1,0));
        Vec3 down=new Vec3(axis.x,axis.y,axis.z).lerp(fore.y(),strength).normalize();
        if (down.lengthSqr()<.1) return fore.move(start);
        Vec3 right=down.cross(fore.z()).normalize();
        if (right.lengthSqr()<.1) right=down.cross(fore.x()).normalize();
        return new Bone(start,right,down,right.cross(down),fore.length());
    }
    static void gauntlets(PlayerModel<?> model,Pose s,boolean free,Ink ink) {
        for(int side:new int[]{-1,1}) {
            if(side!=s.hand() && !free) continue;
            var b=socket(side==1?model.rightArm:model.leftArm,s.arm(side).fore(),side,s.strength());
            cuff(ink,b,side,s.thrust(),.7+s.recoil()*.3,(int)(255*s.strength()));
        }
    }
    // The caster may walk after launching the images. Radiance belongs to the live
    // arm socket, never to the original cast position or a predicted contact.
    private static double pressure(double age) {
        double lock=dev.cleavetime.avenger.EmberRelease.LOCK_ON;
        double beat=dev.cleavetime.avenger.EmberRelease.IMPACT;
        double pressure=.81*bell(age,lock-10.82,lock+2.27,beat);
        for(int i=2;i<dev.cleavetime.avenger.EmberRelease.COUNT;i+=2) {
            double launch=AvengerWake.departure(i);
            pressure+=.51*bell(age,launch-1.7,launch+.54,launch+3.16);
        }
        return pressure;
    }
    static void resonance(PlayerModel<?> model,Pose s,boolean free,EmberCue cue,double age,Ink light) {
        if(cue.move()!=Move.RELEASE)return;
        double beat=dev.cleavetime.avenger.EmberRelease.IMPACT;
        double pulse=cue.contacts().isEmpty() || age<beat?0:1-ramp(age,beat+.74,beat+3.34);
        double wind=.68*bell(age,-.17,1.87,5.16)+pressure(age);
        if(wind+pulse<.03)return;
        for(int side:new int[]{-1,1}) {
            if(side!=s.hand() && !free)continue;
            var b=socket(side==1?model.rightArm:model.leftArm,s.arm(side).fore(),side,s.strength());
            double weight=(side==s.hand()?1:.61)*s.strength();
            double energy=weight*Math.min(1,pulse+wind);
            Vec3 center=b.end().add(b.y().scale(.91));
            Vec3 along=b.y().scale((2.8+7.1*pulse)*weight);
            double radius=(3.2+3.34*wind+3.69*pulse)*weight;
            int hot=AvengerFlame.a(191*energy);
            for(int i=0;i<10;i++) {
                double x=i*.2*Math.PI+side*age*.36;
                Vec3 r=b.x().scale(Math.cos(x)).add(b.z().scale(Math.sin(x)));
                Vec3 edge=r.scale(radius);
                Vec3 next=b.x().scale(Math.cos(x+.2*Math.PI)).add(b.z().scale(Math.sin(x+.2*Math.PI)));
                Vec3 rim=center.add(edge),near=center.add(r.scale(1.92)),other=center.add(next.scale(1.92));
                light.face(near,other,center.add(next.scale(radius)),rim,0x0aeab9,hot,0);
                light.face(near,other,other.subtract(along),near.subtract(along),0x1987c3,hot,0);
                if(pulse>.03 && (i&1)==0) {
                    Vec3 point=center.add(along.scale(.69+.23*Math.cos(i))).add(edge.scale(.41));
                    light.face(near,near.add(next.scale(1.11)),point,point,0x9affed,hot,0);
                }
            }
        }
    }

    static boolean body(LivingEntity p,PlayerModel<?> model,PoseStack mat,MultiBufferSource out,float partial) {
        EmberCue v=action(p);
        if(v==null) return false;
        Pose s=sampleActor(p,partial,v);
        if(s==null) return false;
        boolean free=p.getOffhandItem().isEmpty();
        gauntlets(model,s,free,facets(mat,out,1./16,false));
        if(v.move()==Move.RELEASE)resonance(model,s,free,v,p.level().getGameTime()-v.start()+partial,
                facets(mat,out,1./16,true));
        return true;
    }

    static Pose first(AbstractClientPlayer p,float partial) {
        EmberCue v=action(p);
        if(v==null) return null;
        double time=p.level().getGameTime()+partial;
        if(time>=v.until() || time<v.start()-1.01 || v.prints().isEmpty())return null;
        var s=user(v,time,hand(p),Math.toRadians(v.yaw()),24,1);
        return s.strength()>.03?s:null;
    }
    record View(Vec3 shoulder,Vec3 elbow,Bone fore) {}
    static View view(Pose s,int side) {
        var arm=s.arm(side);
        Vec3 delta=arm.hand().subtract(s.body().at()),upper=arm.elbow().subtract(s.body().at());
        double brace=side==s.hand()?1:.76;
        double speed=s.thrust()*(1-s.recoil()*.31);
        Vec3 elbow=new Vec3(.55*side-upper.x*.015,-.51-upper.y*.022,-.35+upper.z*.021);
        double x=.30*side-delta.x*.031;
        double y=-.24-delta.y*.026-.036*s.load()+.036*speed;
        Vec3 fist=new Vec3(x,y,-.48+delta.z*.037*brace+.093*s.recoil());
        Vec3 rest=new Vec3(.47*side,-.82,-.48);
        fist=rest.lerp(fist,s.strength());
        elbow=rest.add(.08*side,-.15,.22).lerp(elbow,s.strength());
        Vec3 direction=fist.subtract(elbow).normalize();
        elbow=fist.subtract(direction.scale(.32+.056*speed));
        var fore=AvengerMotion.axis(elbow,fist.subtract(elbow),Y,-side*(.3+.64*speed));
        return new View(new Vec3(.49*side,-.69,.02),elbow,fore);
    }
    /** Keep the heat on the near face of the actual gauntlet. Arm pitch, recoil
     * and knuckle positions come from the same View the sleeve uses. */
    static void firstCuff(Ink metal,AvengerCinders embers,View view,Pose s,EmberCue cue,int side,double age) {
        Bone arm=view.fore;
        Bone b=new Bone(arm.at().scale(18),arm.x(),arm.y(),arm.z(),arm.length()*18);
        cuff(metal,b,side,s.thrust(),.72+.28*s.recoil(),255);
        if(cue==null || cue.move()!=Move.RELEASE)return;
        double burst=bell(age,-.5,2,6.43);
        double heat=pressure(age);
        double hit=s.thrust()*(1-.58*s.recoil());
        double power=Math.clamp((.19+burst*.84+heat*.81+hit*.63)*s.strength(),0,1);
        int crystal=tint(0x67ffdb,.42+.58*power);
        double k=b.length()/5.85;
        // The crown of each scaled plate lies proud of the elbow cup.
        for(int i=0;i<3;i++) {
            double y=(.68+1.14*i)*k,width=1.92-.23*i;
            Vec3 tip=b.point(0,y+.63*k,2.35);
            Vec3 ridge=b.point(0,y-.23*k,2.51);
            for(int sign:new int[]{-1,1}) {
                Vec3 heel=b.point(sign*width,y-.82*k,2.11);
                Vec3 lip=b.point(sign*width,y-.18*k,2.17);
                metal.face(heel,ridge,tip,lip,sign==side?0x315975:0x1c3856,255,-1);
                metal.face(lip,tip,tip.lerp(ridge,.23),heel.lerp(lip,.77),crystal,255,-1);
            }
        }
        if(power<.06)return;
        Vec3 drift=arm.y().scale(-.29-.14*hit).add(.052*side,.043,.016);
        for(int j=0;j<2;j++) {
            Vec3 hand=b.point(side*(j==0?1.64:-.94),5.92*k,j==0?.66:1.92).scale(1./18);
            Vec3 curl=new Vec3(side*(j==0?.095:.032),.068+.059*power,.04);
            embers.peel(AvengerCinders.JET,hand,drift,curl,.139,age+j*2.71+side,.87*power);
            if(j==0)embers.peel(AvengerCinders.LIP,hand,drift.scale(.91),curl.scale(1.37),.127,
                    age*1.17+side,.91*power);
        }
    }

    static void firstPerson(PoseStack mat,MultiBufferSource out,AbstractClientPlayer player,Pose s,int light) {
        var cue=AvengerEffects.cue(player);
        double age=cue==null?0:player.level().getGameTime()-cue.start();
        var embers=AvengerCinders.wrist();
        for(int side:new int[]{-s.hand(),s.hand()}) {
            if(side!=s.hand() && !player.getOffhandItem().isEmpty()) continue;
            View v=view(s,side);
            SwordArms.drawArm(mat,out,SwordRelic.lit(light,.43*s.strength()),player,
                    side==1?HumanoidArm.RIGHT:HumanoidArm.LEFT,v.shoulder,v.elbow,.90f,.66f);
            firstCuff(facets(mat,out,1./18,false),embers,v,s,cue,side,age);
        }
        if(!embers.empty())embers.write(out.getBuffer(AvengerCinders.material()),mat.last().pose());
    }
}
