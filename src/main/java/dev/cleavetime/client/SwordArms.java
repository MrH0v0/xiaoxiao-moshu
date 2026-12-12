package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** The vanilla arm and its sleeve rotate as one rigid block. */
final class SwordArms {
    private SwordArms() {}

    static Vec3 hand(SwordRelic.Pose sword, boolean upper, Vec3 dominantSide) {
        Vec3 side=sword.cross().cross(sword.axis()).normalize();
        if(side.dot(dominantSide)<0)side=side.scale(-1);
        Vec3 onHilt=upper?sword.upperGrip():sword.lowerGrip();
        return onHilt.add(side.scale((upper?.055:-.055)*sword.units()));
    }

    static void aim(ModelPart arm,Vec3 hand) {
        Vec3 shoulder=new Vec3(arm.x,arm.y,arm.z).scale(1/16.);
        Vec3 dir=hand.subtract(shoulder).normalize();
        arm.setRotation((float)-Math.acos(Math.clamp(dir.y,-1,1)),(float)Math.atan2(-dir.x,-dir.z),0);
    }

    private static final double INNER_FACE = .070;

    // drawViewArm anchors two fists at their inner faces. For a single fist,
    // center the handle inside the palm instead.
    static Vec3 centered(Vec3 grip, HumanoidArm arm) {
        return grip.add(arm==HumanoidArm.RIGHT?-INNER_FACE:INNER_FACE,0,0);
    }

    static void drawViewArm(PoseStack pose,MultiBufferSource buffers,int light,AbstractClientPlayer player,
                            HumanoidArm hand,Vec3 grip) {
        // A straight arm enters at the lower edge; the inner face of each fist touches the grip.
        int sign=hand==HumanoidArm.RIGHT?1:-1;
        grip=grip.add(sign*INNER_FACE,0,0);
        Vec3 shoulder=new Vec3(sign*.46,-.66,-.035);
        float reach=(float)(1+RitualFrame.smooth((-grip.z-.9)/.61)*.93);
        drawArm(pose,buffers,light,player,hand,shoulder,grip,1,reach);
    }

    static void drawArm(PoseStack pose,MultiBufferSource buffers,int light,AbstractClientPlayer player,
                        HumanoidArm hand,Vec3 shoulder,Vec3 grip,float width,float reach) {
        if(!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer))return;
        boolean right=hand==HumanoidArm.RIGHT;
        Vec3 dir=grip.subtract(shoulder).normalize();
        if(dir.lengthSqr()<.5)return;
        Vec3 pivot=grip.subtract(dir.scale(.55*reach));
        var model=renderer.getModel();
        var skin=buffers.getBuffer(RenderType.entityCutoutNoCull(player.getSkin().texture()));
        pose.pushPose();
        pose.translate(pivot.x,pivot.y,pivot.z);
        pose.mulPose(new Quaternionf().rotationTo(0,1,0,(float)dir.x,(float)dir.y,(float)dir.z));
        pose.scale(width,reach,width);
        pose.translate(right?.055:-.055,0,0);
        renderPart(right?model.rightArm:model.leftArm,pose,skin,light);
        if(player.isModelPartShown(right?PlayerModelPart.RIGHT_SLEEVE:PlayerModelPart.LEFT_SLEEVE))
            renderPart(right?model.rightSleeve:model.leftSleeve,pose,skin,light);
        pose.popPose();
    }
    private static void renderPart(ModelPart part,PoseStack pose,VertexConsumer skin,int light) {
        var saved=part.storePose();boolean shown=part.visible;
        float sx=part.xScale,sy=part.yScale,sz=part.zScale;
        try {
            part.setPos(0,0,0);part.setRotation(0,0,0);
            part.xScale=part.yScale=part.zScale=1;part.visible=true;
            part.render(pose,skin,light,OverlayTexture.NO_OVERLAY);
        } finally {
            part.loadPose(saved);part.xScale=sx;part.yScale=sy;part.zScale=sz;part.visible=shown;
        }
    }
}
