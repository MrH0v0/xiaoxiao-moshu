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
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The diamond sword's diagonal texture, actual baked handheld transform, and vanilla hand placement. */
final class SwordCarry {
    private SwordCarry() {}

    static SwordRelic.Pose eyes(HumanoidArm arm, float attack, float equip) {
        PoseStack pose = new PoseStack();
        moveHand(pose,arm,attack,equip);
        return place(pose, arm, true);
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
        return place(pose, arm, false);
    }

    private static SwordRelic.Pose place(PoseStack poses, HumanoidArm arm, boolean eyes) {
        var game = Minecraft.getInstance();
        boolean left = arm == HumanoidArm.LEFT;
        var context = eyes ? (left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)
                : (left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
        var diamond = game.getItemRenderer().getModel(Items.DIAMOND_SWORD.getDefaultInstance(), game.level, game.player, 0);
        diamond.applyTransform(context, poses, left);
        return fromItemMatrix(poses.last().pose(), eyes);
    }

    static SwordRelic.Pose fromItemMatrix(Matrix4f matrix, boolean eyes) {
        // The native grip lies on the 16px icon diagonal, three pixels in from its lower corner.
        Vec3 hand = new Vec3(matrix.transformPosition(new Vector3f(-.3125F, -.3125F, 0)));
        Vec3 axis = new Vec3(matrix.transformDirection(new Vector3f(1, 1, 0))).normalize();
        Vec3 cross = new Vec3(matrix.transformDirection(new Vector3f(1, -1, 0))).normalize();
        // Perspective keeps the larger relic on precisely the native sight line through the primary hand.
        if (eyes) hand = hand.scale(1.16);
        return new SwordRelic.Pose(hand.subtract(axis.scale(SwordRelic.Pose.alongBlade(839))), axis, cross);
    }

    static Vec3 wrist(PlayerModel<?> model, HumanoidArm arm) {
        PoseStack at = new PoseStack();
        model.translateToHand(arm, at);
        return new Vec3(at.last().pose().transformPosition(new Vector3f(0, 9.5F / 16, 0)));
    }
}