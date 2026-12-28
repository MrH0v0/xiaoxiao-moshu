package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cleavetime.client.FlowerMotion.Bone;
import dev.cleavetime.client.FlowerMotion.Pose;
import dev.cleavetime.client.FlowerMotion.View;
import dev.cleavetime.flower.FlowerSignal;
import dev.cleavetime.flower.FlowerSignal.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import static dev.cleavetime.client.FlowerMotion.ease;
import static dev.cleavetime.client.FlowerMotion.mix;

/** Consume the same server gesture for both cameras. Nothing here alters player movement. */
final class FlowerHands {
    private FlowerHands() {}
    private record Cast(FlowerSignal signal,Pose pose,double held) {}

    private static Cast cast(LivingEntity actor,float partial,double yaw,double pitch) {
        if (!actor.isAlive() || actor.isInvisible() || !actor.getMainHandItem().isEmpty()
                || actor.isSleeping() || actor.isSwimming() || actor.isFallFlying()) return null;
        var list=FlowerSignal.on(actor.level());
        double now=actor.level().getGameTime()+(double)partial;
        for (int i=list.size()-1;i>=0;i--) {
            var s=list.get(i);
            if (s.actor()!=actor.getId()) continue;
            double t=now-(s.hand()?s.intakeStart():s.start());
            if (t<0 || t>=s.lifetime() || (!s.hand() && t>=36)) continue;
            double held=s.hand()?t:Math.max(0,s.start()-s.intakeStart());
            double feet=actor.onGround() && !actor.isPassenger() && !actor.isCrouching()
                    ?1-ease(.025,.37,actor.walkAnimation.speed(partial)):0;
            int hand=actor.getMainArm()==HumanoidArm.RIGHT?1:-1;
            var a=FlowerMotion.sample(s.stage(),t,held,hand,yaw,pitch,feet,actor.getOffhandItem().isEmpty());
            // A finished gesture must not resurrect the previous gesture beneath it.
            return a.weight()>.001?new Cast(s,a,held):null;
        }
        return null;
    }

    static boolean pose(PlayerModel<?> m,LivingEntity actor,float partial) {
        var cast=cast(actor,partial,m.head.yRot,m.head.xRot);
        if (cast==null) return false;
        SwordEffects.preserveStance(m);
        apply(m,cast.pose(),actor.isPassenger() || actor.isCrouching());
        return true;
    }

    static void apply(PlayerModel<?> m,Pose a,boolean seated) {
        boolean right=a.hand()>0;
        if (a.plant()>0) {
            double still=a.plant()/a.weight();
            write(right?m.leftLeg:m.rightLeg,a.lead(),still,still);
            write(right?m.rightLeg:m.leftLeg,a.rear(),still,still);
            m.rightPants.copyFrom(m.rightLeg);
            m.leftPants.copyFrom(m.leftLeg);
        }
        if (!seated) {
            write(m.body,a.torso(),1,1);
            write(m.head,a.head(),1,1);
            m.hat.copyFrom(m.head);
            m.jacket.copyFrom(m.body);
        }
        double place=seated?0:1;
        write(right?m.rightArm:m.leftArm,a.main(),place,a.weight());
        if (a.follow()>0) write(right?m.leftArm:m.rightArm,a.other(),place,a.follow());
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
    }

    private static void write(ModelPart part,Bone target,double position,double turn) {
        var p=target.pos();
        part.setPos((float)mix(part.x,p.x,position),(float)mix(part.y,p.y,position),(float)mix(part.z,p.z,position));
        part.yScale=(float)mix(part.yScale,target.scale(),position);
        if (turn>=.99999) {
            part.setRotation((float)target.pitch(),(float)target.yaw(),(float)target.roll());
        } else {
            var v=FlowerMotion.angles(new Quaternionf().rotationZYX(part.zRot,part.yRot,part.xRot)
                    .slerp(target.rotation(),(float)turn));
            part.setRotation(v.x,v.y,v.z);
        }
    }

    private static FlowerGeometry surface(PoseStack mat,MultiBufferSource out) {
        var vertex=out.getBuffer(RenderType.debugQuads());
        var matrix=mat.last().pose();
        int lod=Minecraft.getInstance().options.particles().get()==ParticleStatus.MINIMAL?1:0;
        return new FlowerGeometry((a,b,c,d,color,alpha)-> {
            int r=color>>16&255,g=color>>8&255,blue=color&255;
            vertex.addVertex(matrix,(float)a.x,(float)a.y,(float)a.z).setColor(r,g,blue,alpha);
            vertex.addVertex(matrix,(float)b.x,(float)b.y,(float)b.z).setColor(r,g,blue,alpha);
            vertex.addVertex(matrix,(float)c.x,(float)c.y,(float)c.z).setColor(r,g,blue,alpha);
            vertex.addVertex(matrix,(float)d.x,(float)d.y,(float)d.z).setColor(r,g,blue,alpha);
        },lod);
    }

    static boolean body(LivingEntity actor,PlayerModel<?> model,PoseStack mat,MultiBufferSource out,float partial) {
        var cast=cast(actor,partial,0,0);
        var arm=actor.getMainArm();
        for (var signal:FlowerSignal.on(actor.level())) {
            if (signal.actor()!=actor.getId() || signal.stage()!=Stage.CROWN) continue;
            double age=actor.level().getGameTime()+(double)partial-signal.start();
            if (age<0 || age>=signal.lifetime()) continue;
            var head=new PoseStack();
            model.head.translateAndRotate(head);
            Vec3 between=SwordCarry.wrist(model,arm).lerp(SwordCarry.wrist(model,arm.getOpposite()),.5);
            surface(mat,out).wear(between,head.last().pose(),signal.kind().ordinal(),age);
        }
        if (cast==null) return false;
        if (cast.pose().stage()!=Stage.CROWN) {
            surface(mat,out).palm(SwordCarry.wrist(model,arm),cast.pose(),cast.held(),cast.signal().kind().ordinal(),false);
        }
        return true;
    }

    static boolean view(AbstractClientPlayer actor,PoseStack mat,MultiBufferSource out,int light,float partial) {
        var cast=cast(actor,partial,0,0);
        if (cast==null) return false;
        var a=cast.pose();
        var arm=actor.getMainArm();
        if (a.follow()>0) arm(mat,out,light,actor,arm.getOpposite(),a.far());
        arm(mat,out,light,actor,arm,a.near());
        var paint=surface(mat,out);
        int kind=cast.signal().kind().ordinal();
        if (a.stage()==Stage.CROWN) paint.weave(a.near().wrist().lerp(a.far().wrist(),.5),kind,a.age());
        else paint.palm(a.near().wrist(),a,cast.held(),kind,true);
        return true;
    }

    private static void arm(PoseStack mat,MultiBufferSource out,int light,AbstractClientPlayer actor,
                            HumanoidArm hand,View view) {
        var p=view.wrist();
        var dir=p.subtract(view.shoulder()).normalize();
        mat.pushPose();
        mat.translate(p.x,p.y,p.z);
        mat.mulPose(new Quaternionf().rotationAxis((float)view.roll(),(float)dir.x,(float)dir.y,(float)dir.z));
        mat.translate(-p.x,-p.y,-p.z);
        SwordArms.drawArm(mat,out,light,actor,hand,view.shoulder(),p,1,1);
        mat.popPose();
    }
}
