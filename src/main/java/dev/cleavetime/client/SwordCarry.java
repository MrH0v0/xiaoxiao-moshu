package dev.cleavetime.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Use the native item transform for an equipped sword, reserving the open pose for projection. */
final class SwordCarry {
    private SwordCarry() {}

    static SwordRelic.Pose eyes(HumanoidArm arm, float attack, float equip, double projected, double sweepTime) {
        PoseStack pose = new PoseStack();
        moveHand(pose,arm,attack,equip);
        var win=Minecraft.getInstance().getWindow();
        double aspect=(double)win.getWidth()/win.getHeight();
        var forming=projected>0 ? SwordStance.projectionBase(pose.last().pose(),arm,aspect,sweepTime) : null;
        if(projected>=1)return forming;
        var rest=place(pose,arm,true,aspect);
        return forming==null ? rest : rest.blend(forming,projected);
    }

    static void moveHand(PoseStack pose,HumanoidArm arm,float attack,float equip) {
        int sign = arm == HumanoidArm.RIGHT ? 1 : -1;
        float rootSwing = Mth.sqrt(attack);
        float arc = Mth.sin(rootSwing * Mth.PI);
        pose.translate(sign * -.4F * arc, .2F * Mth.sin(rootSwing * Mth.TWO_PI), -.2F * Mth.sin(attack * Mth.PI));
        pose.translate(sign * .56F, -.52F - equip * .6F, -.72F);
        pose.mulPose(Axis.YP.rotationDegrees(sign * (45 - 20 * Mth.sin(attack * attack * Mth.PI))));
        pose.mulPose(Axis.ZP.rotationDegrees(sign * -20 * arc));
        pose.mulPose(Axis.XP.rotationDegrees(-80 * arc));
        pose.mulPose(Axis.YP.rotationDegrees(sign * -45));
    }

    static SwordRelic.Pose body(PlayerModel<?> model, HumanoidArm arm) {
        PoseStack pose = new PoseStack();
        model.translateToHand(arm, pose);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate((arm == HumanoidArm.RIGHT ? 1 : -1) / 16., .125, -.625);

        return place(pose,arm,false,1);
    }

    private static SwordRelic.Pose place(PoseStack pose, HumanoidArm arm, boolean eyes, double aspect) {
        var game = Minecraft.getInstance();
        boolean left = arm == HumanoidArm.LEFT;
        var context = eyes ? (left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)
                : (left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
        var diamond = game.getItemRenderer().getModel(Items.DIAMOND_SWORD.getDefaultInstance(), game.level, game.player, 0);
        diamond.applyTransform(context, pose, left);
        return SwordStance.fromItemMatrix(pose.last().pose(),eyes,aspect);
    }

    static Vec3 wrist(PlayerModel<?> model, HumanoidArm arm) {
        PoseStack at = new PoseStack();
        model.translateToHand(arm, at);
        return new Vec3(at.last().pose().transformPosition(new Vector3f(0, 9.5F / 16, 0)));
    }
}