package dev.cleavetime.mixin;

import dev.cleavetime.client.SwordEffects;
import dev.cleavetime.client.ExplosionCaster;
import dev.cleavetime.client.EaRelicHands;
import dev.cleavetime.client.RhoAiasEffects;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class HolySwordArmsMixin {
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("TAIL"))
    private void cleavetime$swordPose(LivingEntity actor,float walk,float step,float age,float yaw,float pitch,CallbackInfo ci) {
        if ((Object)this instanceof PlayerModel<?> model) {
            dev.cleavetime.client.PalmCasting.poseArms(model,actor,age-actor.tickCount);
            SwordEffects.poseArms(model,actor);
            RhoAiasEffects.poseArms(model,actor,age-actor.tickCount);
            ExplosionCaster.poseBody(model,actor,age-actor.tickCount);
            EaRelicHands.poseArms(model,actor,age-actor.tickCount);
        }
    }
}
